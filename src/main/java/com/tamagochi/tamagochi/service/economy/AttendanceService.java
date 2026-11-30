package com.tamagochi.tamagochi.service.economy;

import com.tamagochi.tamagochi.domain.economy.AttendanceCatalog;
import com.tamagochi.tamagochi.domain.economy.AttendanceStamp;
import com.tamagochi.tamagochi.domain.economy.EconomyRules;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.economy.AttendanceStampRepository;
import com.tamagochi.tamagochi.service.point.PointService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 출석 도장 (economy.attendance.enabled, 표는 economy/attendance.json). 날짜는 서버 시계의 한국 날짜다 (앱이 보낸 날짜는 받지 않는다).
 *
 * <ul>
 *   <li>찍을 칸: 마지막 도장이 없으면 1, 있으면 마지막 칸 % 칸 수 + 1. 하루를 놓쳐도 칸은 이어진다</li>
 *   <li>이어서 온 날: 마지막 도장이 어제면 그 값 + 1, 아니면 1. 덤 = min(max, perDay × (이어서 온 날 − 1))</li>
 *   <li>찍기: attendance_stamp 에 INSERT IGNORE (유저 · 날짜 고유) → 1줄이면 잉크(칸 + 덤)를 지급 키 attend-{유저}-{날짜} 로 준다.
 *       화가 회원 2배는 없다. 끄적이가 없는 유저(알만 있는 유저)도 지갑만 있으면 찍을 수 있다</li>
 * </ul>
 */
@Slf4j
@Service
public class AttendanceService {

    private final AttendanceStampRepository repository;
    private final PointService pointService;
    private final EconomyRules rules;
    private final Clock clock;
    private final AttendanceCatalog.Card card;

    public AttendanceService(AttendanceStampRepository repository, PointService pointService, EconomyRules rules, Clock clock) {
        this.repository = repository;
        this.pointService = pointService;
        this.rules = rules;
        this.clock = clock;
        this.card = AttendanceCatalog.card();   // 서버가 뜰 때 읽는다. 잘못된 파일이면 뜨지 않는다
    }

    /** 지금 찍으면 들어갈 칸 · 이어서 온 날 · 잉크 · 덤 */
    record Plan(int slot, int streak, int ink, int bonus) {}

    /** 화면에 보일 상태. nextSlot 은 오늘 찍었으면 null. ink · bonus 는 오늘 찍었으면 받은 것, 아니면 지금 찍으면 받는 것 */
    public record State(boolean stampedToday, int filled, Integer nextSlot, int streak, int ink, int bonus) {}

    public AttendanceCatalog.Card card() {
        return card;
    }

    public boolean enabled() {
        return rules.attendanceEnabled();
    }

    Plan plan(AttendanceStamp last, LocalDate today) {
        int n = card.size();
        int slot = last == null ? 1 : last.getSlot() % n + 1;
        int streak = last != null && last.getStampDate().equals(today.minusDays(1)) ? last.getStreak() + 1 : 1;
        return new Plan(slot, streak, card.slot(slot).ink(), card.streakBonus().bonus(streak));
    }

    /** 지금 상태. 표에 쓰지 않는다 */
    @Transactional(readOnly = true)
    public State state(long userId) {
        LocalDate today = LocalDate.now(clock);
        AttendanceStamp last = repository.findFirstByUserIdOrderByStampDateDesc(userId).orElse(null);
        boolean stamped = last != null && last.getStampDate().equals(today);
        int n = card.size();
        int filled;
        if (last == null) filled = 0;
        else if (last.getSlot() >= n && last.getStampDate().isBefore(today)) filled = 0;   // 판을 다 채운 다음 날은 새 판
        else filled = Math.min(n, last.getSlot());
        int streak = last != null && (stamped || last.getStampDate().equals(today.minusDays(1))) ? last.getStreak() : 0;
        if (stamped) return new State(true, filled, null, streak, last.getInk(), last.getBonus());
        Plan p = plan(last, today);
        return new State(false, filled, p.slot(), streak, p.ink(), p.bonus());
    }

    /** from ~ to(둘 다 포함) 사이에 찍은 날 수 (이번 주 출석: w-attend-5 가 읽는다) */
    @Transactional(readOnly = true)
    public int days(long userId, LocalDate from, LocalDate to) {
        return (int) repository.countByUserIdAndStampDateBetween(userId, from, to);
    }

    /** 오늘 도장을 찍고 받은 잉크(칸 + 덤)를 돌려준다 */
    @Transactional
    public int stamp(User user) {
        if (!rules.attendanceEnabled()) throw new CodedException("ATTENDANCE_OFF", "아직 열리지 않았어요.");
        LocalDate today = LocalDate.now(clock);
        AttendanceStamp last = repository.findFirstByUserIdOrderByStampDateDesc(user.getId()).orElse(null);
        if (last != null && !last.getStampDate().isBefore(today)) throw alreadyStamped();
        Plan p = plan(last, today);
        int rows = repository.stamp(user.getId(), today, p.slot(), p.streak(), p.ink(), p.bonus(), card.version(), LocalDateTime.now(clock));
        if (rows == 0) throw alreadyStamped();   // 같은 날 다른 요청이 먼저 찍었다
        int total = p.ink() + p.bonus();
        pointService.earnPoint(user, total, "attend-" + user.getId() + "-" + today);
        log.info("출석 도장 - user: {}, date: {}, slot: {}, streak: {}, ink: {} + {}", user.getId(), today, p.slot(), p.streak(), p.ink(), p.bonus());
        return total;
    }

    private static CodedException alreadyStamped() {
        return new CodedException("ALREADY_STAMPED", "오늘은 이미 찍었어요.");
    }
}
