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

@SpringBootTest
@ActiveProfiles("test")
@Import(EconomyTestClock.Config.class)
class ProdDefaultsTest {
    static final Map<String, String> EXPECTED = new LinkedHashMap<>();
    static {
        EXPECTED.put("HUNT_POUCH_PER_KILL", "5");
        EXPECTED.put("HUNT_POUCH_CAP", "100");
        EXPECTED.put("HUNT_POUCH_AD_MULTIPLIER", "3");
        EXPECTED.put("HUNT_DRAIN_EVERY", "5");
        EXPECTED.put("HUNT_LIGHT_KILLS", "1000");
        EXPECTED.put("HUNT_PAINTER_DOUBLE_KILLS", "100");
        EXPECTED.put("SPAR_LIGHT_COST", "2");
        EXPECTED.put("SPAR_LIGHT_ROUNDS", "30");
        EXPECTED.put("SPAR_RESCUE_PER_DAY", "20");
        EXPECTED.put("SPAR_RESCUE_WIN_INK", "30");
        EXPECTED.put("SPAR_RESCUE_LOSE_INK", "5");
        EXPECTED.put("ATTENDANCE_ENABLED", "true");
        EXPECTED.put("INK_QUEST_ENABLED", "true");
        EXPECTED.put("STICKER_ENABLED", "true");
        EXPECTED.put("STICKER_HUNT_ENABLED", "true");
        EXPECTED.put("STICKER_OPEN_ENABLED", "false");
        EXPECTED.put("DUEL_FRIENDLY_ENABLED", "false");
        EXPECTED.put("DUEL_LEAGUE_ENABLED", "false");
        EXPECTED.put("DUEL_PUBLIC_FINAL_ENABLED", "true");
        EXPECTED.put("LEAGUE_PRIZE_INK", "1000");
        EXPECTED.put("LEAGUE_PRIZE_RED_INK", "10");
        EXPECTED.put("DRAFT_ENABLED", "false");
        EXPECTED.put("DRAFT_RUNS_PER_DAY", "1");
    }

    @MockitoBean StringRedisTemplate redisTemplate;

    @Autowired ApplicationContext context;
    @Autowired EconomyRules rules;
    @Autowired DailyPlayService dailyPlayService;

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
        assertThat(rules).isEqualTo(new EconomyRules(5, 100, 3, 5, 1000, 100, 2, 30, 20, 30, 5, true, true));
        assertThat(rules.huntLightOn()).isTrue();
        assertThat(rules.sparLightOn()).isTrue();
        assertThat(dailyPlayService.inlineReady()).isTrue();
        assertThat(context.getBeansOfType(TodayController.class)).hasSize(1);
        assertThat(context.getBeansOfType(StickerService.class)).hasSize(1);
        assertThat(context.getBean(StickerService.class).openEnabled()).isFalse();
        StickerPackDropService drops = context.getBean(StickerPackDropService.class);
        assertThat(drops.on()).isTrue();
    }
}
