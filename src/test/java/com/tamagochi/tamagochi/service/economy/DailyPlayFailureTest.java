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
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DailyPlayFailureTest {

    abstract static class Broken {
        @MockitoBean StringRedisTemplate redisTemplate;
        @MockitoBean DailyPlayRepository dailyPlayRepository;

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
                    .hunger(20).strength(80).build());
        }

        Tamagotchi reload() { return tamagotchiRepository.findActiveByUserId(user.getId()).orElseThrow(); }

        int ink() { return walletRepository.findByUserId(user.getId()).orElseThrow().getBalance(); }

        int pouch() { return walletRepository.findByUserId(user.getId()).orElseThrow().pouchAmount(); }

        TrainingResult spar() { return spar(false); }

        TrainingResult spar(boolean hero) {
            TrainingSession session = tamagotchiService.startTraining(user, null);
            clock.plusSeconds(11);
            return tamagotchiService.training(user, session.getId(), 10, "k-" + System.nanoTime(), hero);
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
            assertThat(r.ink()).isEqualTo(5);
            assertThat(r.satiety()).isEqualTo(79);
            assertThat(r.power()).isEqualTo(79);
            assertThat(ink()).isEqualTo(before);
            assertThat(pouch()).isEqualTo(5);

            TrainingResult s = spar();
            assertThat(100 - reload().getHunger()).isEqualTo(69);
            assertThat(reload().getStrength()).isEqualTo(69);
            assertThat(ink() - before).isEqualTo(s.getReward());

            tamagotchiService.feed(user, "feed-" + System.nanoTime());
            assertThat(100 - reload().getHunger()).isGreaterThan(69);
            dailyPlayService.awaitWrites();
        }
    }

    @Nested
    @SpringBootTest(properties = {"economy.hunt.light-kills-per-day=1000", "economy.spar.light-rounds-per-day=30", "economy.spar.light-cost=2"})
    @ActiveProfiles("test")
    @Import(EconomyTestClock.Config.class)
    class LightOnProbeFailed extends Broken {

        @Test
        void 점검이_실패하면_사냥_스파링이_예전_규칙으로_끝까지_간다() {
            assertThat(dailyPlayService.checkInline()).isFalse();
            assertThat(dailyPlayService.inlineReady()).isFalse();

            int before = ink();
            HuntResult r = huntService.hunt(user.getId(), enemy, false);
            assertThat(r.ok()).isTrue();
            assertThat(r.ink()).isEqualTo(5);
            assertThat(r.satiety()).isEqualTo(79);
            assertThat(r.power()).isEqualTo(79);
            assertThat(ink()).isEqualTo(before);

            TrainingResult s = spar();
            assertThat(100 - reload().getHunger()).isEqualTo(69);
            assertThat(reload().getStrength()).isEqualTo(69);
            assertThat(ink() - before).isEqualTo(s.getReward());
            dailyPlayService.awaitWrites();
        }

        @Test
        void 판_번호를_모르면_이웃이_있는_판으로_친다() {
            assertThat(dailyPlayService.checkInline()).isFalse();
            assertThat(tamagotchiService.rescueLeft(user)).isEqualTo(20);

            int before = ink();
            TrainingResult s = spar(true);
            assertThat(s.getRescued()).isTrue();
            assertThat(s.getRescueLeft()).isEqualTo(20);
            assertThat(s.getReward()).isEqualTo(s.isWin() ? 30 : 5);
            assertThat(ink() - before).isEqualTo(s.getReward());
            dailyPlayService.awaitWrites();
        }
    }

    @Nested
    @SpringBootTest(properties = {"economy.hunt.light-kills-per-day=1000", "economy.spar.light-rounds-per-day=30", "economy.spar.light-cost=2",
            "economy.hunt.drain-every=5"})
    @ActiveProfiles("test")
    @Import(EconomyTestClock.Config.class)
    class LightOnBreaksWhileRunning extends Broken {

        @Test
        void 도는_중에_세기가_잇달아_실패하면_예전_규칙으로_넘어간다() {
            doReturn(1).when(dailyPlayRepository).bumpHunts(anyLong(), any(), anyInt(), any());
            doReturn(1).when(dailyPlayRepository).bumpSpars(anyLong(), any(), anyInt(), any());
            doReturn(1).when(dailyPlayRepository).hunts(anyLong(), any());
            doReturn(1).when(dailyPlayRepository).spars(anyLong(), any());
            assertThat(dailyPlayService.checkInline()).isTrue();
            assertThat(dailyPlayService.inlineReady()).isTrue();
            assertThat(huntService.hunt(user.getId(), enemy, false).satiety()).isEqualTo(80);

            RuntimeException dead = new InvalidDataAccessResourceUsageException("Lock wait timeout exceeded");
            doThrow(dead).when(dailyPlayRepository).bumpHunts(anyLong(), any(), anyInt(), any());
            doThrow(dead).when(dailyPlayRepository).bumpSpars(anyLong(), any(), anyInt(), any());
            int before = ink();
            for (int i = 0; i < DailyPlayService.TRIP_AFTER; i++) {
                assertThatThrownBy(() -> huntService.hunt(user.getId(), enemy, false)).isInstanceOf(RuntimeException.class);
            }
            assertThat(ink()).isEqualTo(before);
            assertThat(dailyPlayService.inlineReady()).isFalse();

            HuntResult r = huntService.hunt(user.getId(), enemy, false);
            assertThat(r.ok()).isTrue();
            assertThat(r.ink()).isEqualTo(5);
            assertThat(r.satiety()).isEqualTo(79);
            assertThat(ink()).isEqualTo(before);
            assertThat(pouch()).isEqualTo(10);
            int satiety = 100 - reload().getHunger();
            spar();
            assertThat(100 - reload().getHunger()).isEqualTo(satiety - 10);
            dailyPlayService.awaitWrites();
        }
    }
}
