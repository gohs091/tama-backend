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

/** 가벼운 사냥을 켰을 때 (운영 숫자 1000 · 100, 주머니 5 · 100, 다섯 마리에 하나씩). 오늘은 서버 시계의 한국 날짜다 */
@SpringBootTest(properties = {
        "economy.hunt.drain-every=5",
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

    private int pouch() { return walletRepository.findByUserId(user.getId()).orElseThrow().pouchAmount(); }

    @Test
    void 설정이_그대로_읽힌다() {
        assertThat(rules).isEqualTo(new EconomyRules(5, 100, 3, 5, 1000, 100, 10, 0, false, false));
    }

    @Test
    void 잉크는_지갑이_아니라_주머니로_가고_다섯째_마리에_하나씩_꺼진다() {
        pet(60, 60);
        int before = ink();

        for (int i = 1; i <= 4; i++) {
            HuntResult r = huntService.hunt(user.getId(), enemy, false);
            assertThat(r.ok()).isTrue();
            assertThat(r.ink()).isEqualTo(5);
            assertThat(r.exp()).isEqualTo(2);
            assertThat(r.satiety()).isEqualTo(60);
            assertThat(r.power()).isEqualTo(60);
            assertThat(r.pouch()).isEqualTo(new com.tamagochi.tamagochi.service.plaza.PlazaService.Pouch(5 * i, 100, false));
        }
        HuntResult fifth = huntService.hunt(user.getId(), enemy, false);
        assertThat(fifth.satiety()).isEqualTo(59);
        assertThat(fifth.power()).isEqualTo(59);
        Tamagotchi t = reload();
        assertThat(t.getHunger()).isEqualTo(41);
        assertThat(t.getStrength()).isEqualTo(59);
        assertThat(t.fatigue()).isEqualTo(5);
        assertThat(t.exp()).isEqualTo(10);
        assertThat(pouch()).isEqualTo(25);
        assertThat(ink()).isEqualTo(before);   // 지갑은 그대로 (홈에서 정산)
        assertThat(huntsToday()).isEqualTo(5);
    }

    @Test
    void 스무_마리면_주머니가_가득_차고_그_뒤에도_사냥은_되지만_잉크는_안_든다() {
        pet(60, 60);
        int before = ink();
        for (int i = 0; i < 20; i++) assertThat(huntService.hunt(user.getId(), enemy, false).ok()).isTrue();
        assertThat(pouch()).isEqualTo(100);

        HuntResult r = huntService.hunt(user.getId(), enemy, false);
        assertThat(r.ok()).isTrue();
        assertThat(r.why()).isNull();
        assertThat(r.ink()).isZero();
        assertThat(r.exp()).isEqualTo(2);
        assertThat(r.pouch()).isEqualTo(new com.tamagochi.tamagochi.service.plaza.PlazaService.Pouch(100, 100, true));
        assertThat(pouch()).isEqualTo(100);
        assertThat(ink()).isEqualTo(before);
        Tamagotchi t = reload();
        assertThat(100 - t.getHunger()).isEqualTo(56);   // 스무 마리에 넷
        assertThat(t.getStrength()).isEqualTo(56);
    }

    @Test
    void 화가_회원은_백_마리째까지_주머니에_두_배고_그다음은_아니다_경험치는_늘_두_배() {
        when(membershipService.isPainter(user.getId())).thenReturn(true);
        pet(60, 60);
        alreadyHunted(99);
        int before = ink();

        HuntResult r100 = huntService.hunt(user.getId(), enemy, false);
        assertThat(r100.ink()).isEqualTo(10);
        assertThat(r100.exp()).isEqualTo(4);

        HuntResult r101 = huntService.hunt(user.getId(), enemy, false);
        assertThat(r101.ink()).isEqualTo(5);
        assertThat(r101.exp()).isEqualTo(4);
        assertThat(pouch()).isEqualTo(15);
        assertThat(ink()).isEqualTo(before);
        assertThat(huntsToday()).isEqualTo(101);
    }

    @Test
    void 화가_회원의_두_배도_주머니_상한에서_잘린다() {
        when(membershipService.isPainter(user.getId())).thenReturn(true);
        pet(60, 60);
        for (int i = 0; i < 9; i++) huntService.hunt(user.getId(), enemy, false);
        assertThat(pouch()).isEqualTo(90);
        HuntResult r = huntService.hunt(user.getId(), enemy, false);
        assertThat(r.ink()).isEqualTo(10);
        assertThat(r.pouch().full()).isTrue();
        HuntResult over = huntService.hunt(user.getId(), enemy, false);
        assertThat(over.ink()).isZero();
        assertThat(pouch()).isEqualTo(100);
    }

    @Test
    void 천_마리째까지_가볍고_천한_마리째부터_예전_규칙이다() {
        pet(60, 60);
        alreadyHunted(999);

        HuntResult r1000 = huntService.hunt(user.getId(), enemy, false);   // 다섯의 배수째라 하나씩 꺼진다
        assertThat(r1000.ink()).isEqualTo(5);
        assertThat(r1000.satiety()).isEqualTo(59);

        HuntResult r1001 = huntService.hunt(user.getId(), enemy, false);
        assertThat(r1001.ink()).isEqualTo(5);
        assertThat(r1001.satiety()).isEqualTo(58);
        assertThat(r1001.power()).isEqualTo(58);

        HuntResult r1002 = huntService.hunt(user.getId(), enemy, false);   // 예전 규칙은 매 마리 꺼진다
        assertThat(r1002.satiety()).isEqualTo(57);
        assertThat(pouch()).isEqualTo(15);
    }

    @Test
    void 화가_회원은_예전_규칙_구간에서는_지금처럼_두_배다() {
        when(membershipService.isPainter(user.getId())).thenReturn(true);
        pet(60, 60);
        alreadyHunted(1000);
        HuntResult r = huntService.hunt(user.getId(), enemy, false);
        assertThat(r.ink()).isEqualTo(10);
        assertThat(r.exp()).isEqualTo(4);
        assertThat(r.satiety()).isEqualTo(59);
    }

    @Test
    void 한국_날짜가_바뀌면_다시_첫_마리다() {
        pet(60, 60);
        clock.setKst("2026-12-02T23:59:30");
        alreadyHunted(1500);
        assertThat(huntService.hunt(user.getId(), enemy, false).satiety()).isEqualTo(59);   // 오늘은 예전 규칙: 매 마리 꺼진다

        clock.setKst("2026-12-03T00:00:10");   // 한국 0시를 넘었다 (UTC 로는 아직 12월 2일)
        HuntResult r = huntService.hunt(user.getId(), enemy, false);
        assertThat(r.ink()).isEqualTo(5);
        assertThat(r.satiety()).isEqualTo(59);   // 어제의 마지막 한 마리(예전 규칙)만 꺼졌다
        assertThat(huntsToday()).isEqualTo(1);
        assertThat(dailyPlayRepository.hunts(user.getId(), LocalDate.parse("2026-12-02"))).isEqualTo(1501);
    }

    @Test
    void 배고프면_못_잡고_하루_칸도_주머니도_안_오른다() {
        pet(20, 60);
        HuntResult r = huntService.hunt(user.getId(), enemy, false);
        assertThat(r.ok()).isFalse();
        assertThat(r.why()).isEqualTo("hungry");
        assertThat(r.ink()).isZero();
        assertThat(r.pouch()).isNull();
        assertThat(pouch()).isZero();
        assertThat(huntsToday()).isZero();
        assertThat(dailyPlayRepository.findByUserIdAndPlayDate(user.getId(), LocalDate.now(clock))).isEmpty();
    }

    @Test
    void 지급_도중_실패하면_하루_칸도_주머니도_되돌려진다() {
        pet(60, 60);
        huntService.hunt(user.getId(), enemy, false);
        int before = ink();
        when(sparDropService.roll(any(), anyString(), org.mockito.ArgumentMatchers.anyDouble()))
                .thenThrow(new IllegalStateException("조각 표가 죽었다"));
        assertThatThrownBy(() -> huntService.hunt(user.getId(), enemy, false)).isInstanceOf(IllegalStateException.class);
        assertThat(huntsToday()).isEqualTo(1);
        assertThat(ink()).isEqualTo(before);
        assertThat(pouch()).isEqualTo(5);
        assertThat(reload().fatigue()).isEqualTo(1);
    }
}
