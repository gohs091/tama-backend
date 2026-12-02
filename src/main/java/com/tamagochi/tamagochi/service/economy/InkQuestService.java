package com.tamagochi.tamagochi.service.economy;

import com.tamagochi.tamagochi.domain.economy.EconomyRules;
import com.tamagochi.tamagochi.domain.economy.InkQuestCatalog;
import com.tamagochi.tamagochi.domain.economy.InkQuestCatalog.Metric;
import com.tamagochi.tamagochi.domain.economy.InkQuestCatalog.Period;
import com.tamagochi.tamagochi.domain.economy.InkQuestCatalog.Quest;
import com.tamagochi.tamagochi.domain.sticker.PackPay;
import com.tamagochi.tamagochi.domain.sticker.StickerHuntDrop;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.economy.QuestClaimRepository;
import com.tamagochi.tamagochi.repository.sticker.StickerPackOpenRepository;
import com.tamagochi.tamagochi.service.point.PointService;
import com.tamagochi.tamagochi.service.sticker.StickerService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 잉크 퀘스트 (economy.quest.enabled, 표는 economy/quests.json). 세기는 모두 서버가 한다:
 * 오늘의 퀘스트는 하루 칸(daily_play)의 오늘 줄, 주간은 그 주 월요일 ~ 일요일 줄의 합, ATTEND 는 그 주의 출석 도장 수,
 * CARD 는 그 기간에 사냥에서 주운 계책(sticker_pack_open pay=HUNT, 퀘스트로 받은 장은 들지 않는다).
 * 날짜 · 주는 서버 시계의 한국 날짜다. 날(주)이 바뀌면 못 받은 보상은 사라진다 (그 기간의 세기가 다시 0이다).
 * 받기는 quest_claim 에 INSERT IGNORE (유저 · 퀘스트 · 기간 고유) → 1줄이면 지급 키 quest-{유저}-{기간}-{퀘스트} 로 잉크를,
 * 계책 보상(card)이면 같은 키로 StickerService.questCard 가 계책 한 장을 준다 (한 트랜잭션: 실패하면 받은 줄도 되돌려진다).
 * needs: card 인 퀘스트는 스티커(tamagotchi.sticker.enabled)와 두루마리 보상(tamagotchi.sticker.scroll-reward-enabled)이 켜져 있을 때만 보인다.
 * 화가 회원 2배는 없다.
 */
@Slf4j
@Service
public class InkQuestService {

    private final QuestClaimRepository repository;
    private final DailyPlayService dailyPlayService;
    private final AttendanceService attendanceService;
    private final PointService pointService;
    private final EconomyRules rules;
    private final Clock clock;
    private final InkQuestCatalog.Book book;
    private final StickerPackOpenRepository packOpens;
    private final ObjectProvider<StickerService> stickers;
    private final boolean cardOn;

    @Autowired
    public InkQuestService(QuestClaimRepository repository, DailyPlayService dailyPlayService, AttendanceService attendanceService,
                           PointService pointService, EconomyRules rules, Clock clock,
                           StickerPackOpenRepository packOpens, ObjectProvider<StickerService> stickers,
                           @Value("${tamagotchi.sticker.enabled:false}") boolean stickerOn,
                           @Value("${tamagotchi.sticker.scroll-reward-enabled:false}") boolean scrollOn) {
        this.repository = repository;
        this.dailyPlayService = dailyPlayService;
        this.attendanceService = attendanceService;
        this.pointService = pointService;
        this.rules = rules;
        this.clock = clock;
        this.packOpens = packOpens;
        this.stickers = stickers;
        this.cardOn = stickerOn && scrollOn;
        this.book = InkQuestCatalog.book();   // 서버가 뜰 때 읽는다. 잘못된 파일이면 뜨지 않는다
    }

    /** 계책 퀘스트 없이 (예전 퀘스트만) */
    public InkQuestService(QuestClaimRepository repository, DailyPlayService dailyPlayService, AttendanceService attendanceService,
                           PointService pointService, EconomyRules rules, Clock clock) {
        this(repository, dailyPlayService, attendanceService, pointService, rules, clock, null, null, false, false);
    }

    /** count 는 min(need, 센 수). card: 계책 장 수 보상 (잉크 퀘스트는 0) */
    public record QuestView(String id, String emoji, String title, int count, int need, int ink, boolean done, boolean claimed, String go, int card) {}

    public record Board(List<QuestView> daily, List<QuestView> weekly) {}

    /** 받은 것: 잉크 · 계책 (잉크 퀘스트면 card = null) */
    public record Claimed(int ink, StickerHuntDrop.Sticker card) {}

    public boolean enabled() {
        return rules.questEnabled();
    }

    public static LocalDate monday(LocalDate day) {
        return day.with(DayOfWeek.MONDAY);
    }

    static String period(Quest q, LocalDate today) {
        return (q.period() == Period.DAILY ? today : monday(today)).toString();
    }

    /** 지금 보이는 퀘스트인가 (needs: card 면 스티커 · 두루마리 보상이 켜져 있다) */
    boolean visible(Quest q) {
        if ("card".equals(q.needs()) && !(cardOn && stickers != null && stickers.getIfAvailable() != null)) return false;
        return true;
    }

    private List<Quest> shown(List<Quest> quests) {
        return quests.stream().filter(this::visible).toList();
    }

    /** 오늘 · 이번 주의 센 수 (한 번 읽고 여러 퀘스트가 같이 쓴다) */
    private record Tally(DailyPlayService.Counts today, DailyPlayService.Counts week, int attendWeek, int dailyDone, int cardsToday, int cardsWeek) {}

    private Tally tally(long userId, LocalDate today) {
        LocalDate monday = monday(today);
        DailyPlayService.Counts day = dailyPlayService.today(userId);
        DailyPlayService.Counts week = dailyPlayService.between(userId, monday, monday.plusDays(6));
        int attend = attendanceService.days(userId, monday, monday.plusDays(6));
        int cardsToday = cards(userId, today, today.plusDays(1));
        int cardsWeek = cards(userId, monday, monday.plusDays(7));
        Tally partial = new Tally(day, week, attend, 0, cardsToday, cardsWeek);
        int done = 0;
        for (Quest q : shown(book.daily())) {
            if (q.metric() != Metric.DAILY_DONE && raw(q, partial) >= q.need()) done++;   // 받았는지는 안 본다
        }
        return new Tally(day, week, attend, done, cardsToday, cardsWeek);
    }

    /** [from, to) 날짜에 사냥에서 주운 계책 (계책 퀘스트가 꺼져 있으면 세지 않는다) */
    private int cards(long userId, LocalDate from, LocalDate to) {
        if (!cardOn || packOpens == null) return 0;
        return (int) packOpens.countByUserIdAndPayAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(userId, PackPay.HUNT,
                from.atStartOfDay(clock.getZone()).toInstant(), to.atStartOfDay(clock.getZone()).toInstant());
    }

    private static int raw(Quest q, Tally t) {
        boolean daily = q.period() == Period.DAILY;
        DailyPlayService.Counts c = daily ? t.today() : t.week();
        return switch (q.metric()) {
            case HUNT -> c.hunts();
            case SPAR -> c.spars();
            case CARE -> c.cares();
            case ATTEND -> t.attendWeek();
            case DAILY_DONE -> t.dailyDone();
            case CARD -> daily ? t.cardsToday() : t.cardsWeek();
        };
    }

    /** 지금 목록. 표에 쓰지 않는다 */
    @Transactional(readOnly = true)
    public Board board(long userId) {
        LocalDate today = LocalDate.now(clock);
        Tally t = tally(userId, today);
        Set<String> claimed = repository.findByUserIdAndPeriodIn(userId, List.of(today.toString(), monday(today).toString())).stream()
                .map(c -> c.getQuestId() + "@" + c.getPeriod())
                .collect(Collectors.toSet());
        return new Board(views(shown(book.daily()), t, claimed, today), views(shown(book.weekly()), t, claimed, today));
    }

    private static List<QuestView> views(List<Quest> quests, Tally t, Set<String> claimed, LocalDate today) {
        return quests.stream().map(q -> {
            int count = Math.min(q.need(), raw(q, t));
            return new QuestView(q.id(), q.emoji(), q.title(), count, q.need(), q.ink(), count >= q.need(),
                    claimed.contains(q.id() + "@" + period(q, today)), q.go(), q.card());
        }).toList();
    }

    /** 끝낸 퀘스트의 잉크를 받는다. 받은 잉크를 돌려준다 (계책 보상이면 0) */
    @Transactional
    public int claim(User user, String questId) {
        return claimFull(user, questId).ink();
    }

    /** 끝낸 퀘스트의 보상(잉크 · 계책)을 받는다 */
    @Transactional
    public Claimed claimFull(User user, String questId) {
        if (!rules.questEnabled()) throw new CodedException("QUEST_OFF", "아직 열리지 않았어요.");
        Quest q = book.find(questId).filter(this::visible).orElseThrow(() -> new IllegalArgumentException("없는 퀘스트예요."));
        LocalDate today = LocalDate.now(clock);
        if (raw(q, tally(user.getId(), today)) < q.need()) throw new CodedException("QUEST_NOT_DONE", "아직 다 하지 않았어요.");
        String period = period(q, today);
        int rows = repository.claim(user.getId(), q.id(), period, q.ink(), LocalDateTime.now(clock));
        if (rows == 0) throw new CodedException("QUEST_ALREADY_CLAIMED", "이미 받았어요.");
        String key = "quest-" + user.getId() + "-" + period + "-" + q.id();
        if (q.ink() > 0) pointService.earnPoint(user, q.ink(), key);
        StickerHuntDrop.Sticker card = null;
        if (q.card() > 0) {
            StickerService s = stickers.getIfAvailable();
            if (s == null) throw new CodedException("QUEST_OFF", "아직 열리지 않았어요.");
            for (int k = 1; k <= q.card(); k++) card = s.questCard(user.getId(), k == 1 ? key : key + "-" + k);
        }
        log.info("잉크 퀘스트 - user: {}, quest: {}, period: {}, ink: {}, card: {}", user.getId(), q.id(), period, q.ink(),
                card == null ? null : card.id());
        return new Claimed(q.ink(), card);
    }

    /** 끝냈고 아직 안 받은 퀘스트 수 (홈의 빨간 점) */
    public static int claimable(Board board) {
        return (int) (board.daily().stream().filter(v -> v.done() && !v.claimed()).count()
                + board.weekly().stream().filter(v -> v.done() && !v.claimed()).count());
    }
}
