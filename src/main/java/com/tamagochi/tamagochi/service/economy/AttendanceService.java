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
        this.card = AttendanceCatalog.card();
    }

    record Plan(int slot, int streak, int ink, int bonus) {}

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

    @Transactional(readOnly = true)
    public State state(long userId) {
        LocalDate today = LocalDate.now(clock);
        AttendanceStamp last = repository.findFirstByUserIdOrderByStampDateDesc(userId).orElse(null);
        boolean stamped = last != null && last.getStampDate().equals(today);
        int n = card.size();
        int filled;
        if (last == null) filled = 0;
        else if (last.getSlot() >= n && last.getStampDate().isBefore(today)) filled = 0;
        else filled = Math.min(n, last.getSlot());
        int streak = last != null && (stamped || last.getStampDate().equals(today.minusDays(1))) ? last.getStreak() : 0;
        if (stamped) return new State(true, filled, null, streak, last.getInk(), last.getBonus());
        Plan p = plan(last, today);
        return new State(false, filled, p.slot(), streak, p.ink(), p.bonus());
    }

    @Transactional(readOnly = true)
    public int days(long userId, LocalDate from, LocalDate to) {
        return (int) repository.countByUserIdAndStampDateBetween(userId, from, to);
    }

    @Transactional
    public int stamp(User user) {
        if (!rules.attendanceEnabled()) throw new CodedException("ATTENDANCE_OFF", "아직 열리지 않았어요.");
        LocalDate today = LocalDate.now(clock);
        AttendanceStamp last = repository.findFirstByUserIdOrderByStampDateDesc(user.getId()).orElse(null);
        if (last != null && !last.getStampDate().isBefore(today)) throw alreadyStamped();
        Plan p = plan(last, today);
        int rows = repository.stamp(user.getId(), today, p.slot(), p.streak(), p.ink(), p.bonus(), card.version(), LocalDateTime.now(clock));
        if (rows == 0) throw alreadyStamped();
        int total = p.ink() + p.bonus();
        pointService.earnPoint(user, total, "attend-" + user.getId() + "-" + today);
        log.info("출석 도장 - user: {}, date: {}, slot: {}, streak: {}, ink: {} + {}", user.getId(), today, p.slot(), p.streak(), p.ink(), p.bonus());
        return total;
    }

    private static CodedException alreadyStamped() {
        return new CodedException("ALREADY_STAMPED", "오늘은 이미 찍었어요.");
    }
}
