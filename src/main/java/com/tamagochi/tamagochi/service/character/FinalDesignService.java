package com.tamagochi.tamagochi.service.character;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

@Service
@Slf4j
public class FinalDesignService {
    public record Choice(String name, String line, String body) {}

    static final Duration TTL = Duration.ofDays(30);
    static final int COUNT = 3;

    private final ObjectMapper objectMapper;
    private final StringRedisTemplate redis;
    private final WebClient openAiClient;

    @Value("${openai.api-key:}")
    private String openAiApiKey;

    @Value("${openai.vision-model:gpt-4.1}")
    private String visionModel;

    public FinalDesignService(ObjectMapper objectMapper, StringRedisTemplate redis) {
        this.objectMapper = objectMapper;
        this.redis = redis;
        this.openAiClient = WebClient.builder().baseUrl("https://api.openai.com")
                .codecs(c -> c.defaultCodecs().maxInMemorySize(16 * 1024 * 1024)).build();
    }

    static String key(String owner) {
        return "final-designs:" + owner;
    }

    public List<Choice> choices(String owner, byte[] sketchPng, byte[] doodle, String doodleMime,
                                String originSubject, String inkTheme, boolean refresh) {
        ArrayNode saved = refresh ? null : load(owner).orElse(null);
        if (saved == null) {
            saved = design(sketchPng, doodle, doodleMime, originSubject, inkTheme).orElse(null);
            if (saved == null) return List.of();
            redis.opsForValue().set(key(owner), saved.toString(), TTL);
        }
        return toChoices(saved);
    }

    public Optional<JsonNode> pick(String owner, Integer index) {
        return load(owner).map(arr -> {
            int i = index != null && index >= 0 && index < arr.size() ? index : ThreadLocalRandom.current().nextInt(arr.size());
            return arr.get(i);
        });
    }

    public Optional<JsonNode> designOne(byte[] sketchPng, byte[] doodle, String doodleMime, String originSubject) {
        return designOne(sketchPng, doodle, doodleMime, originSubject, null);
    }

    public Optional<JsonNode> designOne(byte[] sketchPng, byte[] doodle, String doodleMime, String originSubject, String inkTheme) {
        return design(sketchPng, doodle, doodleMime, originSubject, inkTheme).filter(a -> !a.isEmpty())
                .map(a -> a.get(ThreadLocalRandom.current().nextInt(a.size())));
    }

    public void clear(String owner) {
        redis.delete(key(owner));
    }

    Optional<ArrayNode> load(String owner) {
        try {
            String json = redis.opsForValue().get(key(owner));
            if (json == null) return Optional.empty();
            JsonNode node = objectMapper.readTree(json);
            return node.isArray() && !node.isEmpty() ? Optional.of((ArrayNode) node) : Optional.empty();
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    static List<Choice> toChoices(ArrayNode arr) {
        List<Choice> out = new ArrayList<>();
        arr.forEach(c -> out.add(new Choice(c.path("nameKo").asText(""), c.path("lineKo").asText(""), c.path("body").asText(""))));
        return out;
    }

    private Optional<ArrayNode> design(byte[] sketchPng, byte[] doodle, String doodleMime, String originSubject, String inkTheme) {
        try {
            String user = "Origin: " + (originSubject == null || originSubject.isBlank() ? "the creature in the doodle" : originSubject) + ". " +
                    "Ink fed for this evolution: " + (inkTheme == null ? "none (let its own nature decide)" : inkTheme) + ". Design its FINAL form.";
            String mime = doodleMime != null && doodleMime.contains("png") ? "image/png" : "image/jpeg";
            Map<String, Object> body = Map.of(
                    "model", visionModel,
                    "temperature", 0.9,
                    "response_format", Map.of("type", "json_object"),
                    "messages", List.of(
                            Map.of("role", "system", "content", ImagePromptV3.FINAL_DESIGNER_V5),
                            Map.of("role", "user", "content", List.of(
                                    Map.of("type", "text", "text", user),
                                    Map.of("type", "image_url", "image_url", Map.of("url", "data:image/png;base64," + Base64.getEncoder().encodeToString(sketchPng))),
                                    Map.of("type", "image_url", "image_url", Map.of("url", "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(doodle)))))));
            String json = openAiClient.post().uri("/v1/chat/completions")
                    .header("Authorization", "Bearer " + openAiApiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(body)
                    .retrieve().bodyToMono(String.class)
                    .timeout(Duration.ofSeconds(60))
                    .block();
            return parse(objectMapper, objectMapper.readTree(json).path("choices").path(0).path("message").path("content").asText(""));
        } catch (Exception e) {
            log.warn("완성작 디자인 실패: {}", e.getMessage());
            return Optional.empty();
        }
    }

    static Optional<ArrayNode> parse(ObjectMapper om, String content) {
        try {
            JsonNode cands = om.readTree(content).path("candidates");
            if (!cands.isArray()) return Optional.empty();
            ArrayNode out = om.createArrayNode();
            for (JsonNode c : cands) {
                if (out.size() >= COUNT) break;
                if (c.path("nameKo").asText("").isBlank() || c.path("newForm").asText("").isBlank() || c.path("bodyPlan").asText("").isBlank()) continue;
                out.add(c);
            }
            return out.isEmpty() ? Optional.empty() : Optional.of(out);
        } catch (Exception e) {
            return Optional.empty();
        }
    }
}
