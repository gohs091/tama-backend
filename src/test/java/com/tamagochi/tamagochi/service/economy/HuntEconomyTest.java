package com.tamagochi.tamagochi.service.economy;

import com.tamagochi.tamagochi.domain.economy.EconomyRules;
import com.tamagochi.tamagochi.domain.spar.SparRoster;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.economy.DailyPlayRepository;
import com.tamagochi.tamagochi.repository.point.PointWalletRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.farm.FarmService;
import com.tamagochi.tamagochi.service.membership.PainterMembershipService;
import com.tamagochi.tamagochi.service.plaza.HuntService;
import com.tamagochi.tamagochi.service.plaza.PlazaService.HuntResult;
import com.tamagochi.tamagochi.service.spar.SparDropService;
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

/** 본전 사냥을 켰을 때 (권하는 숫자 2 · 2 · 1000 · 100). 오늘은 서버 시계의 한국 날짜다 */
@SpringBootTest(properties = {
        "economy.hunt.ink-per-kill=2",
        "economy.hunt.drain-every=2",
        "economy.hunt.light-kills-per-day=1000",
        "economy.hunt.painter-double-kills-per-day=100"})
@ActiveProfiles("test")
@Import(EconomyTestClock.Config.class)
class HuntEconomyTest {

    @MockitoBean StringRedisTemplate redisTemplate;
    @MockitoBean FarmService farmService;
    @MockitoBean PainterMembershipService membershipService;
    @MockitoBean SparDropService sparDropService;

    @Autowired HuntService huntService;
    @Autowired UserService userService;
    @Autowired TamagotchiRepository tamagotchiRepository;
    @Autowired PointWalletRepository walletRepository;
    @Autowired DailyPlayRepository dailyPlayRepository;
    @Autowired DailyPlayService dailyPlayService;
    @Autowired EconomyRules rules;
    @Autowired EconomyTestClock clock;

    private final String enemy = SparRoster.all().get(0).id();
    private User user;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenReturn(true);
        reset(farmService, membershipService, sparDropService);
        clock.now = Instant.parse("2026-12-02T03:00:00Z");   // 12:00 KST
        user = userService.createUser("toss_hunt_eco_" + System.nanoTime(), "본전");
    }

    private Tamagotchi pet(int satiety, int strength) {
        return tamagotchiRepository.save(Tamagotchi.builder().user(user).name("끄적이").evolutionStage(EvolutionStage.BABY)
                .hunger(100 - satiety).strength(strength).poopCount(0).sleeping(false).build());
    }

    private Tamagotchi reload() { return tamagotchiRepository.findActiveByUserId(user.getId()).orElseThrow(); }

    private int ink() { return walletRepository.findByUserId(user.getId()).orElseThrow().getBalance(); }

    private int huntsToday() { return dailyPlayService.today(user.getId()).hunts(); }

    /** 오늘 이미 n 마리 잡은 것으로 만든다 */
    private void alreadyHunted(int n) {
        LocalDate day = LocalDate.now(clock);
        dailyPlayRepository.open(user.getId(), day, LocalDateTime.now(clock));
        dailyPlayRepository.addHunts(user.getId(), day, n, LocalDateTime.now(clock));
    }

    @Test
    void 설정이_그대로_읽힌다() {
        assertThat(rules).isEqualTo(new EconomyRules(2, 2, 1000, 100, 10, 0, false, false));
    }

    @Test
    void 첫_마리는_잉크_둘에_배가_안_꺼지고_둘째_마리에_하나씩_꺼진다() {
        pet(60, 60);
        int before = ink();

        HuntResult first = huntService.hunt(user.getId(), enemy, false);
        Tamagotchi t = reload();
        assertThat(first.ok()).isTrue();
        assertThat(first.ink()).isEqualTo(2);
        assertThat(first.exp()).isEqualTo(2);
        assertThat(first.satiety()).isEqualTo(60);
        assertThat(first.power()).isEqualTo(60);
        assertThat(t.getHunger()).isEqualTo(40);
        assertThat(t.getStrength()).isEqualTo(60);
        assertThat(t.fatigue()).isEqualTo(1);
        assertThat(t.exp()).isEqualTo(2);
        assertThat(t.getLastTrainedAt()).isNotNull();
        assertThat(ink() - before).isEqualTo(2);

        HuntResult second = huntService.hunt(user.getId(), enemy, false);
        assertThat(second.ink()).isEqualTo(2);
        assertThat(second.satiety()).isEqualTo(59);
        assertThat(second.power()).isEqualTo(59);
        assertThat(reload().fatigue()).isEqualTo(2);
        assertThat(ink() - before).isEqualTo(4);
        assertThat(huntsToday()).isEqualTo(2);
    }

    @Test
    void 열_마리면_잉크_스물에_포만감_파워가_다섯씩_준다() {
        pet(60, 60);
        int before = ink();
        for (int i = 0; i < 10; i++) assertThat(huntService.hunt(user.getId(), enemy, false).ok()).isTrue();
        Tamagotchi t = reload();
        assertThat(ink() - before).isEqualTo(20);
        assertThat(100 - t.getHunger()).isEqualTo(55);
        assertThat(t.getStrength()).isEqualTo(55);
        assertThat(t.fatigue()).isEqualTo(10);
        assertThat(huntsToday()).isEqualTo(10);
    }

    @Test
    void 화가_회원은_백_마리째까지_잉크_두_배고_그다음은_아니다_경험치는_늘_두_배() {
        when(membershipService.isPainter(user.getId())).thenReturn(true);
        pet(60, 60);
        alreadyHunted(99);
        int before = ink();

        HuntResult r100 = huntService.hunt(user.getId(), enemy, false);
        assertThat(r100.ink()).isEqualTo(4);
        assertThat(r100.exp()).isEqualTo(4);

        HuntResult r101 = huntService.hunt(user.getId(), enemy, false);
        assertThat(r101.ink()).isEqualTo(2);
        assertThat(r101.exp()).isEqualTo(4);
        assertThat(ink() - before).isEqualTo(6);
        assertThat(huntsToday()).isEqualTo(101);
    }

    @Test
    void 천_마리째까지_가볍고_천한_마리째부터_예전_규칙이다() {
        pet(60, 60);
        alreadyHunted(999);
        int before = ink();

        HuntResult r1000 = huntService.hunt(user.getId(), enemy, false);   // 짝수째라 하나씩 꺼진다
        assertThat(r1000.ink()).isEqualTo(2);
        assertThat(r1000.satiety()).isEqualTo(59);

        HuntResult r1001 = huntService.hunt(user.getId(), enemy, false);
        assertThat(r1001.ink()).isEqualTo(1);
        assertThat(r1001.satiety()).isEqualTo(58);
        assertThat(r1001.power()).isEqualTo(58);

        HuntResult r1002 = huntService.hunt(user.getId(), enemy, false);   // 예전 규칙은 매 마리 꺼진다
        assertThat(r1002.ink()).isEqualTo(1);
        assertThat(r1002.satiety()).isEqualTo(57);
        assertThat(ink() - before).isEqualTo(4);
    }

    @Test
    void 화가_회원은_예전_규칙_구간에서는_지금처럼_두_배다() {
        when(membershipService.isPainter(user.getId())).thenReturn(true);
        pet(60, 60);
        alreadyHunted(1000);
        HuntResult r = huntService.hunt(user.getId(), enemy, false);
        assertThat(r.ink()).isEqualTo(2);
        assertThat(r.exp()).isEqualTo(4);
        assertThat(r.satiety()).isEqualTo(59);
    }

    @Test
    void 한국_날짜가_바뀌면_다시_첫_마리다() {
        pet(60, 60);
        clock.setKst("2026-12-02T23:59:30");
        alreadyHunted(1500);
        assertThat(huntService.hunt(user.getId(), enemy, false).ink()).isEqualTo(1);   // 오늘은 예전 규칙

        clock.setKst("2026-12-03T00:00:10");   // 한국 0시를 넘었다 (UTC 로는 아직 12월 2일)
        HuntResult r = huntService.hunt(user.getId(), enemy, false);
        assertThat(r.ink()).isEqualTo(2);
        assertThat(r.satiety()).isEqualTo(59);   // 어제의 마지막 한 마리(예전 규칙)만 꺼졌다
        assertThat(huntsToday()).isEqualTo(1);
        assertThat(dailyPlayRepository.hunts(user.getId(), LocalDate.parse("2026-12-02"))).isEqualTo(1501);
    }

    @Test
    void 배고프면_못_잡고_하루_칸도_안_오른다() {
        pet(20, 60);
        HuntResult r = huntService.hunt(user.getId(), enemy, false);
        assertThat(r.ok()).isFalse();
        assertThat(r.why()).isEqualTo("hungry");
        assertThat(r.ink()).isZero();
        assertThat(huntsToday()).isZero();
        assertThat(dailyPlayRepository.findByUserIdAndPlayDate(user.getId(), LocalDate.now(clock))).isEmpty();
    }

    @Test
    void 지급_도중_실패하면_하루_칸도_되돌려진다() {
        pet(60, 60);
        huntService.hunt(user.getId(), enemy, false);
        int before = ink();
        when(sparDropService.roll(any(), anyString(), org.mockito.ArgumentMatchers.anyDouble()))
                .thenThrow(new IllegalStateException("조각 표가 죽었다"));
        assertThatThrownBy(() -> huntService.hunt(user.getId(), enemy, false)).isInstanceOf(IllegalStateException.class);
        assertThat(huntsToday()).isEqualTo(1);
        assertThat(ink()).isEqualTo(before);
        assertThat(reload().fatigue()).isEqualTo(1);
    }
}
