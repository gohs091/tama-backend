package com.tamagochi.tamagochi.service.economy;

import com.tamagochi.tamagochi.domain.tamagotchi.BattleRules;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.tamagotchi.TrainingResult;
import com.tamagochi.tamagochi.domain.tamagotchi.TrainingSession;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.economy.DailyPlayRepository;
import com.tamagochi.tamagochi.repository.point.PointTransactionRepository;
import com.tamagochi.tamagochi.repository.point.PointWalletRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TrainingSessionRepository;
import com.tamagochi.tamagochi.service.membership.PainterMembershipService;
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
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = {
        "economy.spar.light-cost=2",
        "economy.spar.light-rounds-per-day=30"})
@ActiveProfiles("test")
@Import(EconomyTestClock.Config.class)
class SparEconomyTest {

    @MockitoBean StringRedisTemplate redisTemplate;
    @MockitoBean PainterMembershipService membershipService;

    @Autowired TamagotchiService tamagotchiService;
    @Autowired UserService userService;
    @Autowired TamagotchiRepository tamagotchiRepository;
    @Autowired PointWalletRepository walletRepository;
    @Autowired PointTransactionRepository transactionRepository;
    @Autowired TrainingSessionRepository sessionRepository;
    @Autowired DailyPlayRepository dailyPlayRepository;
    @Autowired DailyPlayService dailyPlayService;
    @Autowired EconomyTestClock clock;

    private User user;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenReturn(true);
        reset(membershipService);
        clock.now = Instant.parse("2026-12-02T03:00:00Z");
        user = userService.createUser("toss_spar_eco_" + System.nanoTime(), "스파링");
        tamagotchiRepository.save(Tamagotchi.builder().user(user).name("끄적이").evolutionStage(EvolutionStage.CHILD)
                .hunger(20).strength(80).build());
    }

    private Tamagotchi reload() { return tamagotchiRepository.findActiveByUserId(user.getId()).orElseThrow(); }

    private int ink() { return walletRepository.findByUserId(user.getId()).orElseThrow().getBalance(); }

    private TrainingResult spar(int taps) {
        TrainingSession session = tamagotchiService.startTraining(user, null);
        clock.plusSeconds(11);
        return tamagotchiService.training(user, session.getId(), taps, "k-" + System.nanoTime(), false);
    }

    private TrainingResult heroSpar(boolean win, String key) {
        TrainingSession session = tamagotchiService.startTraining(user, null);
        session.setEnemy(new BattleRules.Enemy(session.getEnemyKey(), 1, win ? 0 : 100_000, 0, 0, 900));
        sessionRepository.save(session);
        clock.plusSeconds(11);
        TrainingResult r = tamagotchiService.training(user, session.getId(), 10, key, true);
        assertThat(r.isWin()).isEqualTo(win);
        return r;
    }

    private TrainingResult heroSpar(boolean win) { return heroSpar(win, "k-" + System.nanoTime()); }

    private void alreadySparred(int n) {
        LocalDate day = LocalDate.now(clock);
        dailyPlayRepository.open(user.getId(), day, LocalDateTime.now(clock));
        dailyPlayRepository.addSpars(user.getId(), day, n, LocalDateTime.now(clock));
    }

    @Test
    void 첫_판은_포만감_파워가_둘씩_줄고_잉크는_지금_식_그대로다() {
        int before = ink();
        TrainingResult r = spar(10);
        Tamagotchi t = reload();
        assertThat(100 - t.getHunger()).isEqualTo(78);
        assertThat(t.getStrength()).isEqualTo(78);
        assertThat(t.fatigue()).isEqualTo(Tamagotchi.FATIGUE_TRAINING);
        assertThat(r.getReward()).isEqualTo(2 + 10 / 5);
        assertThat(ink() - before).isEqualTo(r.getReward());
        assertThat(r.getCost()).isEqualTo(2);
        assertThat(r.getLightLeft()).isEqualTo(29);
        assertThat(dailyPlayService.today(user.getId()).spars()).isEqualTo(1);
    }

    @Test
    void 화가_회원의_잉크_두_배는_그대로다() {
        when(membershipService.isPainter(user.getId())).thenReturn(true);
        int before = ink();
        TrainingResult r = spar(10);
        assertThat(r.getReward()).isEqualTo((2 + 2) * 2);
        assertThat(ink() - before).isEqualTo(8);
        assertThat(100 - reload().getHunger()).isEqualTo(78);
    }

    @Test
    void 히어로가_이기면_이웃이_이긴_잉크를_지면_진_잉크를_준다() {
        int before = ink();
        assertThat(tamagotchiService.rescueLeft(user)).isEqualTo(20);
        TrainingResult won = heroSpar(true);
        assertThat(won.getRescued()).isTrue();
        assertThat(won.getReward()).isEqualTo(30);
        assertThat(won.getRescueLeft()).isEqualTo(19);
        assertThat(tamagotchiService.rescueLeft(user)).isEqualTo(19);
        TrainingResult lost = heroSpar(false);
        assertThat(lost.getRescued()).isTrue();
        assertThat(lost.getReward()).isEqualTo(5);
        assertThat(lost.getRescueLeft()).isEqualTo(18);
        assertThat(ink() - before).isEqualTo(35);
        assertThat(won.getCost()).isEqualTo(2);
    }

    @Test
    void 하루_한도를_넘으면_잉크만_멈추고_경험치는_그대로_오른다() {
        alreadySparred(19);
        assertThat(tamagotchiService.rescueLeft(user)).isEqualTo(1);
        TrainingResult last = heroSpar(true);
        assertThat(last.getRescued()).isTrue();
        assertThat(last.getRescueLeft()).isZero();
        assertThat(tamagotchiService.rescueLeft(user)).isZero();

        int before = ink();
        int expBefore = reload().exp();
        String key = "k-" + System.nanoTime();
        TrainingResult over = heroSpar(true, key);
        assertThat(over.getRescued()).isFalse();
        assertThat(over.getRescueLeft()).isZero();
        assertThat(over.getReward()).isZero();
        assertThat(ink()).isEqualTo(before);
        assertThat(transactionRepository.findByIdempotencyKey(key + "-earn")).isEmpty();
        assertThat(over.getExpGain()).isPositive().isEqualTo(last.getExpGain());
        assertThat(reload().exp()).isEqualTo(expBefore + over.getExpGain());
    }

    @Test
    void 이웃이_주는_잉크도_화가_회원은_두_배다() {
        when(membershipService.isPainter(user.getId())).thenReturn(true);
        int before = ink();
        assertThat(heroSpar(true).getReward()).isEqualTo(60);
        assertThat(heroSpar(false).getReward()).isEqualTo(10);
        assertThat(ink() - before).isEqualTo(70);
    }

    @Test
    void 히어로가_아니면_이웃_칸이_비어_있다() {
        TrainingResult r = spar(10);
        assertThat(r.getRescued()).isNull();
        assertThat(r.getRescueLeft()).isNull();
    }

    @Test
    void 서른한_판째부터는_예전처럼_열씩_준다() {
        alreadySparred(29);
        TrainingResult r30 = spar(10);
        assertThat(r30.getCost()).isEqualTo(2);
        assertThat(r30.getLightLeft()).isZero();
        TrainingResult r31 = spar(10);
        assertThat(r31.getCost()).isEqualTo(10);
        assertThat(r31.getLightLeft()).isZero();
        Tamagotchi t = reload();
        assertThat(100 - t.getHunger()).isEqualTo(80 - 2 - 10);
        assertThat(t.getStrength()).isEqualTo(80 - 2 - 10);
    }

    @Test
    void 너무_일찍_낸_결과는_거절되고_세지_않는다() {
        TrainingSession session = tamagotchiService.startTraining(user, null);
        clock.plusSeconds(2);
        assertThatThrownBy(() -> tamagotchiService.training(user, session.getId(), 10, "k-early", false))
                .isInstanceOf(IllegalStateException.class);
        assertThat(dailyPlayService.today(user.getId()).spars()).isZero();
        assertThat(100 - reload().getHunger()).isEqualTo(80);
    }

    @Test
    void 한국_날짜가_바뀌면_다시_가볍다() {
        clock.setKst("2026-12-02T23:59:00");
        alreadySparred(30);
        TrainingSession session = tamagotchiService.startTraining(user, null);
        clock.setKst("2026-12-02T23:59:40");
        assertThat(tamagotchiService.training(user, session.getId(), 10, "k-" + System.nanoTime(), false).getCost()).isEqualTo(10);

        TrainingSession next = tamagotchiService.startTraining(user, null);
        clock.setKst("2026-12-03T00:00:30");
        TrainingResult r = tamagotchiService.training(user, next.getId(), 10, "k-" + System.nanoTime(), false);
        assertThat(r.getCost()).isEqualTo(2);
        assertThat(r.getLightLeft()).isEqualTo(29);
        assertThat(dailyPlayRepository.spars(user.getId(), LocalDate.parse("2026-12-02"))).isEqualTo(31);
        assertThat(dailyPlayRepository.spars(user.getId(), LocalDate.parse("2026-12-03"))).isEqualTo(1);
    }
}
