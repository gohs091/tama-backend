package com.tamagochi.tamagochi.service.economy;

import com.fasterxml.jackson.databind.JsonNode;
import com.tamagochi.tamagochi.domain.economy.AttendanceCatalog;
import com.tamagochi.tamagochi.domain.economy.EconomyRules;
import com.tamagochi.tamagochi.domain.sticker.StickerHuntDrop;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.point.PointWalletRepository;
import com.tamagochi.tamagochi.service.membership.PainterMembershipService;
import com.tamagochi.tamagochi.service.point.VisitRewardService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * "오늘의 할 일" 창 (/api/today): 출석 · 잉크 퀘스트 · 접속 보상까지 남은 시간 · 오늘 논 수. 세 API 모두 이 모양(TodayView)을 돌려준다.
 * 조회는 아무것도 주지 않고 표에 쓰지 않는다 (접속 보상도 받지 않는다).
 */
@Service
@RequiredArgsConstructor
public class TodayService {

    private final AttendanceService attendanceService;
    private final InkQuestService inkQuestService;
    private final DailyPlayService dailyPlayService;
    private final VisitRewardService visitRewardService;
    private final PointWalletRepository pointWalletRepository;
    private final PainterMembershipService membershipService;
    private final EconomyRules rules;
    private final Clock clock;

    /** card: 퀘스트로 받은 계책 한 장 (사냥 덤 stk 와 같은 꼴, 없으면 null) */
    public record TodayView(String date, int balance, int granted, int claimable, AttendanceView attendance, VisitView visit,
                            QuestsView quests, PlayView play, StickerHuntDrop.Sticker card) {}

    /** 꺼져 있으면 enabled=false 에 나머지는 비운다 (목록은 빈 배열) */
    public record AttendanceView(boolean enabled, boolean stampedToday, int filled, Integer nextSlot, int streak, TodayInk today,
                                 List<SlotView> slots, AttendanceCatalog.StreakBonus streakBonus) {
        static final AttendanceView OFF = new AttendanceView(false, false, 0, null, 0, null, List.of(), null);
    }

    public record TodayInk(int ink, int bonus, int total) {}

    public record SlotView(int slot, int ink, boolean stamped, boolean big, JsonNode extra) {}

    public record VisitView(int amount, long nextInSeconds) {}

    public record QuestsView(boolean enabled, List<InkQuestService.QuestView> daily, List<InkQuestService.QuestView> weekly,
                             long dailyResetInSeconds, long weeklyResetInSeconds) {
        static final QuestsView OFF = new QuestsView(false, List.of(), List.of(), 0, 0);
    }

    /**
     * 오늘 논 수와 사냥 · 스파링의 숫자 (4단계의 앱이 쓴다). huntInk 는 다음 한 마리의 잉크(화가 2배 전).
     * painterDoubleLeft: 화가 회원이 아니면 0, 화가 회원의 2배에 하루 상한이 없으면 -1, 있으면 오늘 남은 마리 수
     */
    public record PlayView(int hunts, int huntLightLeft, int huntInk, int painterDoubleLeft, int spars, int sparLightLeft, int sparLightCost) {}

    @Transactional(readOnly = true)
    public TodayView view(User user) {
        return build(user, 0, null);
    }

    /** 오늘 도장을 찍고 새 상태를 돌려준다 (granted = 받은 잉크) */
    @Transactional
    public TodayView attend(User user) {
        int granted = attendanceService.stamp(user);
        return build(user, granted, null);
    }

    /** 끝낸 퀘스트의 보상을 받고 새 상태를 돌려준다 (granted = 받은 잉크, card = 받은 계책) */
    @Transactional
    public TodayView claimQuest(User user, String questId) {
        InkQuestService.Claimed got = inkQuestService.claimFull(user, questId);
        return build(user, got.ink(), got.card());
    }

    private TodayView build(User user, int granted, StickerHuntDrop.Sticker card) {
        long userId = user.getId();
        LocalDate today = LocalDate.now(clock);
        int balance = pointWalletRepository.findByUserId(userId).map(w -> w.getBalance()).orElse(0);
        boolean painter = membershipService.isPainter(userId);

        AttendanceView attendance = attendanceService.enabled() ? attendance(userId) : AttendanceView.OFF;
        QuestsView quests = QuestsView.OFF;
        int claimableQuests = 0;
        if (inkQuestService.enabled()) {
            InkQuestService.Board board = inkQuestService.board(userId);
            ZonedDateTime now = ZonedDateTime.now(clock);
            long dailyReset = Duration.between(now, today.plusDays(1).atStartOfDay(clock.getZone())).toSeconds();
            long weeklyReset = Duration.between(now, InkQuestService.monday(today).plusDays(7).atStartOfDay(clock.getZone())).toSeconds();
            quests = new QuestsView(true, board.daily(), board.weekly(), dailyReset, weeklyReset);
            claimableQuests = InkQuestService.claimable(board);
        }
        int claimable = (attendance.enabled() && !attendance.stampedToday() ? 1 : 0) + claimableQuests;

        VisitRewardService.Peek peek = visitRewardService.peek(user);
        return new TodayView(today.toString(), balance, granted, claimable, attendance,
                new VisitView(peek.amount(), peek.nextInSeconds()), quests, play(userId, painter), card);
    }

    private AttendanceView attendance(long userId) {
        AttendanceService.State s = attendanceService.state(userId);
        AttendanceCatalog.Card card = attendanceService.card();
        List<SlotView> slots = new ArrayList<>();
        for (AttendanceCatalog.Slot slot : card.slots()) {
            slots.add(new SlotView(slot.slot(), slot.ink(), slot.slot() <= s.filled(), slot.big(), slot.extra()));
        }
        return new AttendanceView(true, s.stampedToday(), s.filled(), s.nextSlot(), s.streak(),
                new TodayInk(s.ink(), s.bonus(), s.ink() + s.bonus()), List.copyOf(slots), card.streakBonus());
    }

    private PlayView play(long userId, boolean painter) {
        DailyPlayService.Counts c = dailyPlayService.today(userId);
        int light = rules.huntLightKillsPerDay();
        int cap = rules.huntPainterDoubleKillsPerDay();
        int painterLeft = !painter ? 0 : (cap < 0 || light == 0) ? -1 : Math.max(0, Math.min(cap, light) - c.hunts());
        return new PlayView(c.hunts(), Math.max(0, light - c.hunts()), rules.huntInk(c.hunts() + 1, false), painterLeft,
                c.spars(), Math.max(0, rules.sparLightRoundsPerDay() - c.spars()), rules.sparCost(c.spars() + 1));
    }
}
