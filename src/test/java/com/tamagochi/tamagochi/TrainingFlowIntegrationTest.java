package com.tamagochi.tamagochi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
import com.tamagochi.tamagochi.service.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TrainingFlowIntegrationTest.FixedClockConfig.class)
class TrainingFlowIntegrationTest {
    static class MutableClock extends Clock {
        volatile Instant now = Instant.parse("2026-10-26T03:00:00Z");

        @Override public ZoneId getZone() { return ZoneId.of("Asia/Seoul"); }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock();
        }
    }

    @MockitoBean
    @SuppressWarnings("unused")
    StringRedisTemplate redisTemplate;

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired MutableClock clock;
    @Autowired AuthTokenService tokens;
    @Autowired UserService userService;
    @Autowired TamagotchiRepository tamagotchiRepository;

    private String userId;
    private String bearer;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenReturn(true);

        userId = "toss_it_" + System.nanoTime();
        User user = userService.createUser(userId, "it");
        tamagotchiRepository.save(Tamagotchi.builder()
                .user(user).name("끄적이").evolutionStage(EvolutionStage.ADULT)
                .hunger(20).strength(80).build());
        bearer = "Bearer " + tokens.issue(userId);
    }

    private MvcResult startTraining() throws Exception {
        return mvc.perform(post("/api/tamagotchi/training/start")
                        .header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tossUserId\":\"" + userId + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
    }

    private org.springframework.test.web.servlet.ResultActions submit(String sessionId, int taps) throws Exception {
        return mvc.perform(post("/api/tamagotchi/training")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"tossUserId\":\"" + userId + "\",\"sessionId\":\"" + sessionId
                        + "\",\"clickCount\":" + taps + ",\"idempotencyKey\":\"k-" + System.nanoTime() + "\"}"));
    }

    @Test
    @DisplayName("로그인 → 시작 → 너무 이른 제출은 거절 → 5초 뒤 제출은 성공하고 프로모션이 기록되며 → 같은 세션 재제출은 거절")
    void fullFlow() throws Exception {
        JsonNode started = objectMapper.readTree(startTraining().getResponse().getContentAsString());
        String sessionId = started.path("sessionId").asText();
        assertThat(sessionId).isNotBlank();
        assertThat(started.path("minSeconds").asLong()).isEqualTo(5);
        assertThat(started.path("enemy").path("name").asText()).isNotBlank();
        assertThat(started.path("enemy").path("imageUrl").asText()).contains("/public/spar/" + started.path("enemy").path("key").asText() + ".v1.png");
        assertThat(started.path("enemy").path("drops").size()).isBetween(1, 5);
        assertThat(started.path("enemy").path("taps").asInt()).isBetween(15, 40);

        submit(sessionId, 90).andExpect(status().isBadRequest());

        clock.now = clock.now.plusSeconds(11);
        submit(sessionId, 90).andExpect(status().isOk())
                .andExpect(jsonPath("$.promotion.result").value("RECORDED"))
                .andExpect(jsonPath("$.promotion.tier").value(2))
                .andExpect(jsonPath("$.promotion.amount").value(2))
                .andExpect(jsonPath("$.promotion.remainingToday").value(2))
                .andExpect(jsonPath("$.pendingExp").value(15))
                .andExpect(jsonPath("$.mightGain").value(1))
                .andExpect(jsonPath("$.win").isBoolean())
                .andExpect(jsonPath("$.inEvolutionZone").value(false));

        submit(sessionId, 90).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("hero 를 보내면 시작 · 결과에 이웃 칸이 오고, 보내지 않으면 칸이 없다")
    void heroFieldsOnlyWhenAsked() throws Exception {
        JsonNode plain = objectMapper.readTree(startTraining().getResponse().getContentAsString());
        assertThat(plain.has("rescueLeft")).isFalse();
        clock.now = clock.now.plusSeconds(11);
        submit(plain.path("sessionId").asText(), 90).andExpect(status().isOk())
                .andExpect(jsonPath("$.reward").value(15))
                .andExpect(jsonPath("$.rescued").doesNotExist())
                .andExpect(jsonPath("$.rescueLeft").doesNotExist());

        JsonNode hero = objectMapper.readTree(mvc.perform(post("/api/tamagotchi/training/start")
                        .header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tossUserId\":\"" + userId + "\",\"hero\":true}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(hero.path("rescueLeft").isInt()).isTrue();
        clock.now = clock.now.plusSeconds(11);
        JsonNode result = objectMapper.readTree(mvc.perform(post("/api/tamagotchi/training")
                        .header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tossUserId\":\"" + userId + "\",\"sessionId\":\"" + hero.path("sessionId").asText()
                                + "\",\"clickCount\":90,\"hero\":true,\"idempotencyKey\":\"k-" + System.nanoTime() + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(result.path("rescued").asBoolean()).isTrue();
        assertThat(result.path("reward").asInt()).isEqualTo(result.path("win").asBoolean() ? 30 : 5);
        assertThat(result.path("rescueLeft").isInt()).isTrue();
    }

    @Test
    @DisplayName("프로모션 안내는 구간표와 오늘 남은 횟수를 알려주고, 남의 ID로는 볼 수 없다")
    void promotionInfo() throws Exception {
        mvc.perform(get("/api/promotion/training/" + userId).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.remainingToday").value(3))
                .andExpect(jsonPath("$.tiers[0].minTaps").value(30))
                .andExpect(jsonPath("$.tiers[1].amount").value(2));

        String sessionId = objectMapper.readTree(startTraining().getResponse().getContentAsString()).path("sessionId").asText();
        clock.now = clock.now.plusSeconds(11);
        submit(sessionId, 90).andExpect(status().isOk());
        mvc.perform(get("/api/promotion/training/" + userId).header("Authorization", bearer))
                .andExpect(jsonPath("$.remainingToday").value(2));

        mvc.perform(get("/api/promotion/training/toss_someone_else").header("Authorization", bearer))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("훈련하면 경험치가 바로 오르지 않고 대기하며, 광고를 본 뒤 받아야 오르고(레벨 업), 광고 보너스는 더 없고, 한 번만 받는다")
    void expIsClaimedAfterAd() throws Exception {
        var user = userService.createUser("toss_claim_" + System.nanoTime(), "claim");
        tamagotchiRepository.save(Tamagotchi.builder().user(user).name("끄적이")
                .evolutionStage(EvolutionStage.BABY).hunger(20).strength(80).build());
        String tossId = user.getTossUserId();
        String claimBearer = "Bearer " + tokens.issue(tossId);
        String body = "{\"tossUserId\":\"" + tossId + "\"}";

        String sessionId = objectMapper.readTree(mvc.perform(post("/api/tamagotchi/training/start")
                        .header("Authorization", claimBearer).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).path("sessionId").asText();
        clock.now = clock.now.plusSeconds(11);
        mvc.perform(post("/api/tamagotchi/training").header("Authorization", claimBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tossUserId\":\"" + tossId + "\",\"sessionId\":\"" + sessionId
                                + "\",\"clickCount\":90,\"idempotencyKey\":\"k-" + System.nanoTime() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingExp").value(15))
                .andExpect(jsonPath("$.level").value(1))
                .andExpect(jsonPath("$.evoGain").value(3));
        mvc.perform(get("/api/tamagotchi/" + tossId).header("Authorization", claimBearer))
                .andExpect(jsonPath("$.level").value(1))
                .andExpect(jsonPath("$.pendingExp").value(15))
                .andExpect(jsonPath("$.evolutionLevel").value(6))
                .andExpect(jsonPath("$.weightDg").value(99))
                .andExpect(jsonPath("$.might").value(1));

        mvc.perform(post("/api/tamagotchi/evo-gauge/claim").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/tamagotchi/evo-gauge/claim").header("Authorization", claimBearer)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"tossUserId\":\"toss_someone_else\"}"))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/tamagotchi/evo-gauge/claim").header("Authorization", claimBearer)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.level").value(2))
                .andExpect(jsonPath("$.might").value(6))
                .andExpect(jsonPath("$.pendingExp").value(0))
                .andExpect(jsonPath("$.evoGauge").value(2));

        mvc.perform(post("/api/tamagotchi/evo-gauge/claim").header("Authorization", claimBearer)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("세션 없이 낸 결과는 거절한다")
    void withoutSession() throws Exception {
        submit("", 90).andExpect(status().isBadRequest());
        submit("not-a-session", 90).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("토큰 없이는 401, 남의 ID로는 403")
    void authIsEnforced() throws Exception {
        mvc.perform(post("/api/tamagotchi/training/start")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tossUserId\":\"" + userId + "\"}"))
                .andExpect(status().isUnauthorized());

        mvc.perform(post("/api/tamagotchi/training/start")
                        .header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tossUserId\":\"toss_someone_else\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("로그인 엔드포인트는 토큰 없이 부를 수 있다 (코드가 없으면 401)")
    void loginEndpointIsOpen() throws Exception {
        mvc.perform(post("/api/auth/toss")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"\"}"))
                .andExpect(status().isUnauthorized());
    }
}
