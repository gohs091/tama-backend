package com.tamagochi.tamagochi.service.economy;

import com.tamagochi.tamagochi.domain.spar.SparRoster;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.tamagotchi.TrainingResult;
import com.tamagochi.tamagochi.domain.tamagotchi.TrainingSession;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.economy.DailyPlayRepository;
import com.tamagochi.tamagochi.repository.point.PointWalletRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.plaza.HuntService;
import com.tamagochi.tamagochi.service.plaza.PlazaService.HuntResult;
import com.tamagochi.tamagochi.service.tamagotchi.TamagotchiService;
import com.tamagochi.tamagochi.service.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.InvalidDataAccessResourceUsageException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 하루 칸(daily_play)이 죽었을 때 (표가 없다, 문장이 안 돈다): 기본 설정이면 사냥 · 스파링 · 먹이기가 예전 규칙으로 끝까지 간다.
 * 가벼운 사냥 · 스파링을 켰을 때만 "오늘 몇 번째"가 숫자에 쓰이므로 그때는 지급과 함께 실패한다.
 */
class DailyPlayFailureTest {

    abstract static class Broken {
        @MockitoBean StringRedisTemplate redisTemplate;
        @MockitoBean DailyPlayRepository dailyPlayRepository;   // 모든 문장이 실패하는 하루 칸

        @Autowired HuntService huntService;
        @Autowired TamagotchiService tamagotchiService;
        @Autowired DailyPlayService dailyPlayService;
        @Autowired UserService userService;
        @Autowired TamagotchiRepository tamagotchiRepository;
        @Autowired PointWalletRepository walletRepository;
        @Autowired EconomyTestClock clock;

        User user;
        final String enemy = SparRoster.all().get(0).id();

        @BeforeEach
        @SuppressWarnings("unchecked")
        void setUp() {
            ValueOperations<String, String> ops = mock(ValueOperations.class);
            when(redisTemplate.opsForValue()).thenReturn(ops);
            when(ops.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenReturn(true);
            RuntimeException dead = new InvalidDataAccessResourceUsageException("Table 'daily_play' doesn't exist");
            when(dailyPlayRepository.bumpHunts(anyLong(), any(), anyInt(), any())).thenThrow(dead);
            when(dailyPlayRepository.bumpSpars(anyLong(), any(), anyInt(), any())).thenThrow(dead);
            when(dailyPlayRepository.bumpCares(anyLong(), any(), anyInt(), any())).thenThrow(dead);
            when(dailyPlayRepository.hunts(anyLong(), any())).thenThrow(dead);
            when(dailyPlayRepository.spars(anyLong(), any())).thenThrow(dead);
            clock.now = Instant.parse("2026-12-02T03:00:00Z");
            user = userService.createUser("toss_dp_broken_" + System.nanoTime(), "하루칸고장");
            tamagotchiRepository.save(Tamagotchi.builder().user(user).name("끄적이").evolutionStage(EvolutionStage.CHILD)
                    .hunger(20).strength(80).build());   // 포만감 80 · 파워 80
        }

        Tamagotchi reload() { return tamagotchiRepository.findActiveByUserId(user.getId()).orElseThrow(); }

        int ink() { return walletRepository.findByUserId(user.getId()).orElseThrow().getBalance(); }

        TrainingResult spar() {
            TrainingSession session = tamagotchiService.startTraining(user, null);
            clock.plusSeconds(11);
            return tamagotchiService.training(user, session.getId(), 10, "k-" + System.nanoTime());
        }
    }

    @Nested
    @SpringBootTest
    @ActiveProfiles("test")
    @Import(EconomyTestClock.Config.class)
    class DefaultSettings extends Broken {

        @Test
        void 사냥_스파링_먹이기가_예전_규칙으로_끝까지_간다() {
            int before = ink();
            HuntResult r = huntService.hunt(user.getId(), enemy, false);
            assertThat(r.ok()).isTrue();
            assertThat(r.ink()).isEqualTo(1);
            assertThat(r.satiety()).isEqualTo(79);
            assertThat(r.power()).isEqualTo(79);
            assertThat(ink() - before).isEqualTo(1);

            TrainingResult s = spar();
            assertThat(100 - reload().getHunger()).isEqualTo(69);
            assertThat(reload().getStrength()).isEqualTo(69);
            assertThat(ink() - before).isEqualTo(1 + s.getReward());

            tamagotchiService.feed(user, "feed-" + System.nanoTime());
            assertThat(100 - reload().getHunger()).isGreaterThan(69);
            dailyPlayService.awaitWrites();   // 실패한 쓰기는 로그만 남고 밖으로 안 나온다
        }
    }

    @Nested
    @SpringBootTest(properties = {"economy.hunt.light-kills-per-day=1000", "economy.spar.light-rounds-per-day=30", "economy.spar.light-cost=2"})
    @ActiveProfiles("test")
    @Import(EconomyTestClock.Config.class)
    class LightOn extends Broken {

        @Test
        void 하루_상한이_읽는_수를_못_세면_그_한_마리_한_판은_되돌려진다() {
            int before = ink();
            assertThatThrownBy(() -> huntService.hunt(user.getId(), enemy, false)).isInstanceOf(RuntimeException.class);
            assertThatThrownBy(this::spar).isInstanceOf(RuntimeException.class);
            assertThat(ink()).isEqualTo(before);
            assertThat(100 - reload().getHunger()).isEqualTo(80);
            assertThat(reload().fatigue()).isZero();
        }
    }
}
