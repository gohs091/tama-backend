package com.tamagochi.tamagochi.service.economy;

import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.economy.DailyPlayRepository;
import com.tamagochi.tamagochi.repository.point.PointWalletRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.point.PointService;
import com.tamagochi.tamagochi.service.tamagotchi.TamagotchiService;
import com.tamagochi.tamagochi.service.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 하루 칸(daily_play): 올리기 · 동시에 올리기 · 기간의 합 · 먹이기 세기. 기본 설정(지금 동작)으로 뜬다 */
@SpringBootTest
@ActiveProfiles("test")
@Import(EconomyTestClock.Config.class)
class DailyPlayServiceTest {

    @MockitoBean StringRedisTemplate redisTemplate;

    @Autowired DailyPlayService service;
    @Autowired DailyPlayRepository repository;
    @Autowired UserService userService;
    @Autowired TamagotchiService tamagotchiService;
    @Autowired TamagotchiRepository tamagotchiRepository;
    @Autowired PointService pointService;
    @Autowired PointWalletRepository walletRepository;
    @Autowired EconomyTestClock clock;

    private User user;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenReturn(true);
        clock.now = Instant.parse("2026-12-02T03:00:00Z");
        user = userService.createUser("toss_daily_" + System.nanoTime(), "하루");
    }

    @Test
    void 서버가_뜰_때_점검이_통과하고_점검_줄은_남지_않는다() {
        assertThat(service.inlineReady()).isTrue();   // ApplicationReadyEvent 에서 이미 점검했다
        assertThat(service.checkInline()).isTrue();
        assertThat(repository.findAll().stream().filter(d -> d.getUserId() == DailyPlayService.PROBE_USER_ID)).isEmpty();
    }

    @Test
    void 줄이_없으면_0이고_첫_올리기가_줄을_만든다() {
        assertThat(service.today(user.getId())).isEqualTo(DailyPlayService.Counts.ZERO);
        assertThat(repository.findByUserIdAndPlayDate(user.getId(), LocalDate.parse("2026-12-02"))).isEmpty();

        assertThat(service.addHunt(user.getId())).isEqualTo(1);
        assertThat(service.addHunt(user.getId())).isEqualTo(2);
        assertThat(service.addSpar(user.getId())).isEqualTo(1);
        service.addCares(user.getId(), 3);
        service.awaitWrites();
        assertThat(service.today(user.getId())).isEqualTo(new DailyPlayService.Counts(2, 1, 3));
        assertThat(repository.findAll().stream().filter(d -> d.getUserId().equals(user.getId())).count()).isEqualTo(1);
    }

    @Test
    void 같은_유저를_두_스레드가_백_번씩_올리면_이백이다() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        List<Thread> threads = new ArrayList<>();
        for (int k = 0; k < 2; k++) {
            boolean hunt = k == 0;
            Thread t = new Thread(() -> {
                try {
                    start.await();
                    for (int i = 0; i < 100; i++) {
                        service.addHunt(user.getId());
                        if (hunt) service.addCares(user.getId(), 1); else service.addSpar(user.getId());
                    }
                } catch (Throwable e) {
                    failure.compareAndSet(null, e);
                }
            });
            threads.add(t);
            t.start();
        }
        start.countDown();
        for (Thread t : threads) t.join(60_000);
        service.awaitWrites();
        assertThat(failure.get()).isNull();
        assertThat(service.today(user.getId())).isEqualTo(new DailyPlayService.Counts(200, 100, 100));
    }

    @Test
    void 기간의_합은_그_날들만_더한다() {
        clock.setKst("2026-11-30T10:00:00");   // 월요일
        service.addHunt(user.getId());
        clock.setKst("2026-12-01T10:00:00");
        service.addHunt(user.getId());
        service.addSpar(user.getId());
        clock.setKst("2026-12-06T23:59:59");   // 일요일 끝
        service.addCares(user.getId(), 2);
        service.awaitWrites();
        clock.setKst("2026-12-07T00:00:00");   // 다음 주 월요일
        service.addHunt(user.getId());

        assertThat(service.between(user.getId(), LocalDate.parse("2026-11-30"), LocalDate.parse("2026-12-06")))
                .isEqualTo(new DailyPlayService.Counts(2, 1, 2));
        assertThat(service.between(user.getId(), LocalDate.parse("2026-12-07"), LocalDate.parse("2026-12-13")))
                .isEqualTo(new DailyPlayService.Counts(1, 0, 0));
        assertThat(service.today(user.getId())).isEqualTo(new DailyPlayService.Counts(1, 0, 0));
    }

    @Test
    void 고기_하나_알약_하나_회복은_먹인_개수만큼_센다() {
        tamagotchiRepository.save(Tamagotchi.builder().user(user).name("끄적이").evolutionStage(EvolutionStage.CHILD)
                .hunger(70).strength(30).build());   // 포만감 30 · 파워 30
        tamagotchiService.feed(user, "feed-" + System.nanoTime());
        service.awaitWrites();
        assertThat(service.today(user.getId()).cares()).isEqualTo(1);
        tamagotchiService.eatPill(user, "pill-" + System.nanoTime());
        service.awaitWrites();
        assertThat(service.today(user.getId()).cares()).isEqualTo(2);

        int before = walletRepository.findByUserId(user.getId()).orElseThrow().getBalance();
        tamagotchiService.recover(user, "recover-" + System.nanoTime());
        service.awaitWrites();
        int items = (before - walletRepository.findByUserId(user.getId()).orElseThrow().getBalance()) / 5;   // 한 개에 잉크 5
        assertThat(items).isEqualTo(8);   // 고기 4 · 알약 4
        assertThat(service.today(user.getId()).cares()).isEqualTo(2 + items);
    }

    @Test
    void 먹이기가_실패해_되돌려지면_세지_않는다() {
        tamagotchiRepository.save(Tamagotchi.builder().user(user).name("끄적이").evolutionStage(EvolutionStage.CHILD)
                .hunger(70).strength(30).build());
        int balance = walletRepository.findByUserId(user.getId()).orElseThrow().getBalance();
        if (balance > 0) pointService.usePoint(user, balance, "drain-" + System.nanoTime());   // 잉크가 없다
        assertThatThrownBy(() -> tamagotchiService.feed(user, "feed-" + System.nanoTime())).isInstanceOf(RuntimeException.class);
        service.awaitWrites();
        assertThat(service.today(user.getId()).cares()).isZero();
        assertThat(repository.findByUserIdAndPlayDate(user.getId(), LocalDate.parse("2026-12-02"))).isEmpty();
    }
}
