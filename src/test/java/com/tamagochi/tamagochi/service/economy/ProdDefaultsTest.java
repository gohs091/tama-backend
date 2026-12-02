package com.tamagochi.tamagochi.service.economy;

import com.tamagochi.tamagochi.controller.economy.TodayController;
import com.tamagochi.tamagochi.domain.economy.EconomyRules;
import com.tamagochi.tamagochi.service.sticker.StickerPackDropService;
import com.tamagochi.tamagochi.service.sticker.StickerService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 운영의 기본값 (2026-11-30: 검은 잉크 벌이 · 출석 · 잉크 퀘스트 · 스티커 봉지를 켠 값).
 * docker-compose.prod.yml 의 ${VAR:-기본} 이 GitHub 변수가 비었을 때 들어가는 값이고, application-prod.yml 의 ${VAR:기본} 은
 * 같은 값이어야 한다 (compose 밖에서 prod 프로필로 띄워도 같게). 그 값으로 앱이 뜨고, 하루 칸 점검을 통과하고, /api/today ·
 * 스티커 빈이 생기는지 본다. application.yml(로컬 · 테스트)의 기본은 예전 동작 그대로다 (EconomyDefaultsTest).
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(EconomyTestClock.Config.class)
class ProdDefaultsTest {

    /** 주인이 켜 달라고 한 값 (2026-11-30) */
    static final Map<String, String> EXPECTED = new LinkedHashMap<>();
    static {
        EXPECTED.put("HUNT_INK_PER_KILL", "2");
        EXPECTED.put("HUNT_DRAIN_EVERY", "2");
        EXPECTED.put("HUNT_LIGHT_KILLS", "1000");
        EXPECTED.put("HUNT_PAINTER_DOUBLE_KILLS", "100");
        EXPECTED.put("SPAR_LIGHT_COST", "2");
        EXPECTED.put("SPAR_LIGHT_ROUNDS", "30");
        EXPECTED.put("ATTENDANCE_ENABLED", "true");
        EXPECTED.put("INK_QUEST_ENABLED", "true");
        EXPECTED.put("STICKER_ENABLED", "true");
        EXPECTED.put("STICKER_HUNT_ENABLED", "true");
        EXPECTED.put("STICKER_OPEN_ENABLED", "false");   // 2026-12-01: 봉지 뜯기는 끈다 (토스에서는 유료 뽑기를 팔지 않는다)
        EXPECTED.put("DUEL_FRIENDLY_ENABLED", "false");  // 2026-12-01: 광장 1대1 카드 듀얼은 앱 화면이 나온 뒤 켠다
        EXPECTED.put("DUEL_LEAGUE_ENABLED", "false");    // 2026-12-01: 매일 카드 듀얼 대회도 앱 화면이 나온 뒤 켠다
        EXPECTED.put("DUEL_PUBLIC_FINAL_ENABLED", "true");   // 2026-12-02: 지난 대회 결승을 누구나 다시 보기 (대회가 꺼져 있으면 쓰이지 않는다)
        EXPECTED.put("LEAGUE_PRIZE_INK", "1000");        // 2026-12-01: 매일 대회 우승 보상 (대회가 꺼져 있으면 쓰이지 않는다)
        EXPECTED.put("LEAGUE_PRIZE_RED_INK", "10");
        EXPECTED.put("SCROLL_REWARD_ENABLED", "false");  // 2026-12-02: 두루마리 보상 · 계책 퀘스트는 앱 화면이 나온 뒤 켠다
    }

    @MockitoBean StringRedisTemplate redisTemplate;

    @Autowired ApplicationContext context;
    @Autowired EconomyRules rules;
    @Autowired DailyPlayService dailyPlayService;

    /** compose 가 GitHub 변수가 비었을 때 넘기는 값으로 띄운다 (application.yml 의 ${VAR:...} 가 이 이름을 읽는다) */
    @DynamicPropertySource
    static void composeDefaults(DynamicPropertyRegistry registry) throws IOException {
        Map<String, String> compose = composeDefaults();
        for (String name : EXPECTED.keySet()) registry.add(name, () -> compose.get(name));
    }

    static Map<String, String> composeDefaults() throws IOException {
        return defaults(Path.of("docker-compose.prod.yml"), Pattern.compile("\\$\\{([A-Z_]+):-([^}]*)}"));
    }

    static Map<String, String> prodYmlDefaults() throws IOException {
        return defaults(Path.of("src/main/resources/application-prod.yml"), Pattern.compile("\\$\\{([A-Z_]+):([^}]*)}"));
    }

    private static Map<String, String> defaults(Path file, Pattern p) throws IOException {
        Map<String, String> out = new LinkedHashMap<>();
        Matcher m = p.matcher(Files.readString(file, StandardCharsets.UTF_8));
        while (m.find()) out.putIfAbsent(m.group(1), m.group(2));
        return out;
    }

    @Test
    void compose_와_application_prod_의_기본값이_정한_값으로_같다() throws IOException {
        Map<String, String> compose = composeDefaults();
        Map<String, String> prod = prodYmlDefaults();
        EXPECTED.forEach((name, value) -> {
            assertThat(compose.get(name)).as("docker-compose.prod.yml " + name).isEqualTo(value);
            assertThat(prod.get(name)).as("application-prod.yml " + name).isEqualTo(value);
        });
    }

    @Test
    void 그_값으로_앱이_뜨고_다_켜진다() {
        assertThat(rules).isEqualTo(new EconomyRules(2, 2, 1000, 100, 2, 30, true, true));
        assertThat(rules.huntLightOn()).isTrue();
        assertThat(rules.sparLightOn()).isTrue();
        assertThat(dailyPlayService.inlineReady()).isTrue();   // 하루 칸 점검 통과 → 가벼운 사냥 · 스파링이 실제로 돈다
        assertThat(context.getBeansOfType(TodayController.class)).hasSize(1);   // /api/today
        assertThat(context.getBeansOfType(StickerService.class)).hasSize(1);    // /api/stickers/**
        assertThat(context.getBean(StickerService.class).openEnabled()).isFalse();   // 봉지 뜯기는 끔 (PACK_OPEN_OFF)
        StickerPackDropService drops = context.getBean(StickerPackDropService.class);
        assertThat(drops.on()).isTrue();                                         // 광장 사냥의 덤
        // 2026-12-02: 두루마리 보상은 운영 기본 끔 → 빈이 없다 (스티커는 켜져 있어도). 계책 퀘스트(needs: card)도 안 보인다
        assertThat(context.getBeansOfType(com.tamagochi.tamagochi.service.sticker.StickerScrollService.class)).isEmpty();
        InkQuestService quests = context.getBean(InkQuestService.class);
        var book = com.tamagochi.tamagochi.domain.economy.InkQuestCatalog.book();
        assertThat(book.daily()).anyMatch(q -> "card".equals(q.needs()));
        java.util.stream.Stream.concat(book.daily().stream(), book.weekly().stream())
                .forEach(q -> assertThat(quests.visible(q)).as(q.id()).isEqualTo(q.needs() == null));
    }
}
