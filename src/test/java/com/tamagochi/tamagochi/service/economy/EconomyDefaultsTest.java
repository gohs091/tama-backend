package com.tamagochi.tamagochi.service.economy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamagochi.tamagochi.domain.economy.EconomyRules;
import com.tamagochi.tamagochi.domain.spar.SparRoster;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.tamagotchi.TrainingResult;
import com.tamagochi.tamagochi.domain.tamagotchi.TrainingSession;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.point.PointWalletRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.membership.PainterMembershipService;
import com.tamagochi.tamagochi.service.plaza.HuntService;
import com.tamagochi.tamagochi.service.plaza.PlazaService.HuntResult;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

/**
 * 설정을 안 바꾸면(application.yml 기본: 로컬 · 테스트. 운영은 application-prod.yml 에서 켠 값이 기본) 사냥 · 스파링이 2026-11 과 한 글자도 다르지 않다: 잉크 · 포만감 · 파워 · 응답.
 * 다른 것은 하루 칸(daily_play)에 수가 쌓이는 것뿐이다.
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(EconomyTestClock.Config.class)
class EconomyDefaultsTest {

    @MockitoBean StringRedisTemplate redisTemplate;
    @MockitoBean PainterMembershipService membershipService;

    @Autowired EconomyRules rules;
    @Autowired HuntService huntService;
    @Autowired TamagotchiService tamagotchiService;
    @Autowired DailyPlayService dailyPlayService;
    @Autowired UserService userService;
    @Autowired TamagotchiRepository tamagotchiRepository;
    @Autowired PointWalletRepository walletRepository;
    @Autowired ObjectMapper objectMapper;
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
        user = userService.createUser("toss_eco_default_" + System.nanoTime(), "그대로");
        tamagotchiRepository.save(Tamagotchi.builder().user(user).name("끄적이").evolutionStage(EvolutionStage.CHILD)
                .hunger(20).strength(80).build());   // 포만감 80 · 파워 80
    }

    private Tamagotchi reload() { return tamagotchiRepository.findActiveByUserId(user.getId()).orElseThrow(); }

    private int ink() { return walletRepository.findByUserId(user.getId()).orElseThrow().getBalance(); }

    @Test
    void 기본_설정은_지금_동작이다() {
        assertThat(rules).isEqualTo(EconomyRules.legacy());
    }

    @Test
    void 사냥은_주머니에_다섯씩_넣고_매_마리_하나씩_꺼지고_화가는_열이다() {
        String enemy = SparRoster.all().get(0).id();
        int before = ink();
        for (int i = 1; i <= 3; i++) {
            HuntResult r = huntService.hunt(user.getId(), enemy, false);
            assertThat(r.ink()).isEqualTo(5);
            assertThat(r.pouch().amount()).isEqualTo(5 * i);
            assertThat(r.satiety()).isEqualTo(80 - i);
            assertThat(r.power()).isEqualTo(80 - i);
        }
        assertThat(ink()).isEqualTo(before);   // 지갑에는 바로 들어가지 않는다 (홈에서 정산)
        dailyPlayService.awaitWrites();   // 기본 설정이면 커밋 뒤에 따로 센다
        assertThat(dailyPlayService.today(user.getId()).hunts()).isEqualTo(3);   // 하루 칸은 쌓인다 (수집 기록)

        when(membershipService.isPainter(user.getId())).thenReturn(true);
        HuntResult painter = huntService.hunt(user.getId(), enemy, false);
        assertThat(painter.ink()).isEqualTo(10);
        assertThat(painter.satiety()).isEqualTo(76);
    }

    @Test
    void 스파링은_열씩_줄고_응답에_새_칸이_없다() {
        int before = ink();
        TrainingSession session = tamagotchiService.startTraining(user, null);
        clock.plusSeconds(11);
        TrainingResult r = tamagotchiService.training(user, session.getId(), 10, "k-" + System.nanoTime());
        Tamagotchi t = reload();
        assertThat(100 - t.getHunger()).isEqualTo(70);
        assertThat(t.getStrength()).isEqualTo(70);
        assertThat(r.getReward()).isEqualTo(2 + 10 / 5);
        assertThat(ink() - before).isEqualTo(r.getReward());
        dailyPlayService.awaitWrites();
        assertThat(dailyPlayService.today(user.getId()).spars()).isEqualTo(1);

        JsonNode json = objectMapper.valueToTree(r);
        assertThat(json.has("cost")).isFalse();
        assertThat(json.has("lightLeft")).isFalse();
        assertThat(json.has("reward")).isTrue();
    }
}
