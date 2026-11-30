package com.tamagochi.tamagochi.service.economy;

import com.tamagochi.tamagochi.exception.CodedException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/** 출석 도장판 (50 · 50 · 80 · 50 · 80 · 100 · 200, 이어서 오면 하루 10씩 최대 30) */
class AttendanceServiceTest extends TodayTestBase {

    @Autowired AttendanceService attendanceService;

    private int stamp() {
        return attendanceService.stamp(user);
    }

    private void nextDay() {
        clock.plusDays(1);
    }

    @Test
    void 첫_도장은_1번_칸_50_이어서_1일_덤_0() {
        int before = ink();
        AttendanceService.State s = attendanceService.state(user.getId());
        assertThat(s).isEqualTo(new AttendanceService.State(false, 0, 1, 0, 50, 0));

        assertThat(stamp()).isEqualTo(50);
        assertThat(ink() - before).isEqualTo(50);
        assertThat(attendanceService.state(user.getId())).isEqualTo(new AttendanceService.State(true, 1, null, 1, 50, 0));
        assertThat(hasTransaction("attend-" + user.getId() + "-2026-12-02")).isTrue();
        var row = stampRepository.findFirstByUserIdOrderByStampDateDesc(user.getId()).orElseThrow();
        assertThat(row.getSlot()).isEqualTo(1);
        assertThat(row.getStreak()).isEqualTo(1);
        assertThat(row.getCardVersion()).isEqualTo(1);
    }

    @Test
    void 다음_날은_2번_칸에_덤_10_하루_건너면_3번_칸에_덤_0() {
        stamp();
        nextDay();
        assertThat(attendanceService.state(user.getId()).streak()).isEqualTo(1);   // 어제 찍었으면 이어지는 중
        assertThat(stamp()).isEqualTo(50 + 10);
        clock.plusDays(2);   // 하루 건넜다
        AttendanceService.State s = attendanceService.state(user.getId());
        assertThat(s.streak()).isZero();
        assertThat(s.nextSlot()).isEqualTo(3);   // 칸은 이어진다
        assertThat(s.filled()).isEqualTo(2);
        assertThat(stamp()).isEqualTo(80);
        assertThat(attendanceService.state(user.getId()).streak()).isEqualTo(1);
    }

    @Test
    void 이어서_오면_덤은_30에서_멈추고_7번_칸은_200_8번째는_다시_1번_칸() {
        int[] expected = {50, 50 + 10, 80 + 20, 50 + 30, 80 + 30, 100 + 30, 200 + 30, 50 + 30};
        int before = ink();
        int sum = 0;
        for (int i = 0; i < expected.length; i++) {
            if (i > 0) nextDay();
            if (i == 7) {
                assertThat(attendanceService.state(user.getId()).filled()).as("판을 다 채운 다음 날은 새 판").isZero();
            }
            assertThat(stamp()).as("%d번째", i + 1).isEqualTo(expected[i]);
            sum += expected[i];
            if (i == 6) assertThat(attendanceService.state(user.getId()).filled()).as("7번 칸을 찍은 날").isEqualTo(7);
        }
        assertThat(ink() - before).isEqualTo(sum);
        assertThat(attendanceService.state(user.getId()).filled()).isEqualTo(1);
        assertThat(attendanceService.state(user.getId()).streak()).isEqualTo(8);
    }

    @Test
    void 같은_날_두_번은_ALREADY_STAMPED_이고_잉크는_한_번() {
        int before = ink();
        stamp();
        assertThatThrownBy(this::stamp).isInstanceOf(CodedException.class).extracting("code").isEqualTo("ALREADY_STAMPED");
        assertThat(ink() - before).isEqualTo(50);
        assertThat(transactionsStartingWith("attend-" + user.getId() + "-")).isEqualTo(1);
    }

    @Test
    void 두_스레드가_같이_찍어도_한_번() throws Exception {
        int before = ink();
        CountDownLatch start = new CountDownLatch(1);
        List<Object> results = new CopyOnWriteArrayList<>();
        List<Thread> threads = new ArrayList<>();
        for (int k = 0; k < 2; k++) {
            Thread t = new Thread(() -> {
                try {
                    start.await();
                    results.add(stamp());
                } catch (Throwable e) {
                    results.add(e);
                }
            });
            threads.add(t);
            t.start();
        }
        start.countDown();
        for (Thread t : threads) t.join(30_000);
        assertThat(results).hasSize(2);
        assertThat(results.stream().filter(r -> r instanceof Integer).count()).isEqualTo(1);
        assertThat(ink() - before).isEqualTo(50);
        assertThat(stampRepository.countByUserIdAndStampDateBetween(user.getId(),
                java.time.LocalDate.parse("2026-12-02"), java.time.LocalDate.parse("2026-12-02"))).isEqualTo(1);
    }

    @Test
    void 자정_직전과_직후는_다른_날이다() {
        clock.setKst("2026-12-02T23:59:00");
        stamp();
        clock.setKst("2026-12-03T00:01:00");
        assertThat(attendanceService.state(user.getId()).stampedToday()).isFalse();
        assertThat(stamp()).isEqualTo(60);
        assertThat(hasTransaction("attend-" + user.getId() + "-2026-12-03")).isTrue();
    }

    @Test
    void 화가_회원도_두_배가_아니다() {
        when(membershipService.isPainter(user.getId())).thenReturn(true);
        int before = ink();
        assertThat(stamp()).isEqualTo(50);
        assertThat(ink() - before).isEqualTo(50);
    }

    @Test
    void 이번_주_출석한_날을_센다() {
        clock.setKst("2026-11-30T09:00:00");   // 월요일
        stamp();
        clock.setKst("2026-12-02T09:00:00");
        stamp();
        clock.setKst("2026-12-06T23:59:00");   // 일요일
        stamp();
        clock.setKst("2026-12-07T00:00:00");   // 다음 주 월요일
        stamp();
        assertThat(attendanceService.days(user.getId(), java.time.LocalDate.parse("2026-11-30"), java.time.LocalDate.parse("2026-12-06"))).isEqualTo(3);
        assertThat(attendanceService.days(user.getId(), java.time.LocalDate.parse("2026-12-07"), java.time.LocalDate.parse("2026-12-13"))).isEqualTo(1);
    }
}
