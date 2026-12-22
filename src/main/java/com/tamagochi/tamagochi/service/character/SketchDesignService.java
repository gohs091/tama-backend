package com.tamagochi.tamagochi.service.character;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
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
import java.util.function.IntUnaryOperator;

@Service
@Slf4j
public class SketchDesignService {
    public record Choice(String line) {}

    public record Source(byte[] babyPng, byte[] doodle, String doodleMime, DoodleSubject origin, String faction, String inkTheme) {}

    static final Duration TTL = Duration.ofDays(30);
    static final int COUNT = 3;

    private final ObjectMapper objectMapper;
    private final StringRedisTemplate redis;
    private final WebClient openAiClient;

    @Value("${openai.api-key:}")
    private String openAiApiKey;

    @Value("${openai.vision-model:gpt-4.1}")
    private String visionModel;

    public SketchDesignService(ObjectMapper objectMapper, StringRedisTemplate redis) {
        this.objectMapper = objectMapper;
        this.redis = redis;
        this.openAiClient = WebClient.builder().baseUrl("https://api.openai.com")
                .codecs(c -> c.defaultCodecs().maxInMemorySize(16 * 1024 * 1024)).build();
    }

    static String key(String owner) {
        return "sketch-designs:" + owner;
    }

    public List<Choice> choices(String owner, Source source, boolean refresh) {
        ObjectNode saved = ensure(owner, source, refresh);
        if (saved == null) return List.of();
        save(owner, saved);
        return toChoices((ArrayNode) saved.get("candidates"));
    }

    public Optional<JsonNode> pick(String owner, Source source, Integer index) {
        ObjectNode saved = ensure(owner, source, false);
        if (saved == null) return Optional.empty();
        ArrayNode candidates = (ArrayNode) saved.get("candidates");
        int i = index != null && index >= 0 && index < candidates.size() ? index
                : pickIndex(candidates.size(), saved.path("last").asInt(-1), n -> ThreadLocalRandom.current().nextInt(n));
        saved.put("last", i);
        save(owner, saved);
        return Optional.of(candidates.get(i));
    }

    public Optional<JsonNode> designOne(Source source) {
        return design(source).filter(a -> !a.isEmpty()).map(a -> a.get(ThreadLocalRandom.current().nextInt(a.size())));
    }

    static int pickIndex(int size, int last, IntUnaryOperator random) {
        if (size <= 1) return 0;
        if (last < 0 || last >= size) return random.applyAsInt(size);
        int i = random.applyAsInt(size - 1);
        return i >= last ? i + 1 : i;
    }

    static boolean reusable(JsonNode saved, String inkTheme, boolean refresh) {
        return !refresh && saved != null && saved.path("candidates").isArray() && !saved.path("candidates").isEmpty()
                && saved.path("ink").asText("").equals(inkTheme == null ? "" : inkTheme);
    }

    static List<Choice> toChoices(ArrayNode candidates) {
        List<Choice> out = new ArrayList<>();
        candidates.forEach(c -> out.add(new Choice(c.path("lineKo").asText(""))));
        return out;
    }

    private ObjectNode ensure(String owner, Source source, boolean refresh) {
        ObjectNode saved = load(owner).orElse(null);
        if (reusable(saved, source.inkTheme(), refresh)) return saved;
        ArrayNode fresh = design(source).orElse(null);
        if (fresh == null) return null;
        ObjectNode made = objectMapper.createObjectNode().put("ink", source.inkTheme() == null ? "" : source.inkTheme()).put("last", -1);
        made.set("candidates", fresh);
        return made;
    }

    Optional<ObjectNode> load(String owner) {
        try {
            String json = redis.opsForValue().get(key(owner));
            if (json == null) return Optional.empty();
            JsonNode node = objectMapper.readTree(json);
            return node.isObject() ? Optional.of((ObjectNode) node) : Optional.empty();
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private void save(String owner, ObjectNode saved) {
        try {
            redis.opsForValue().set(key(owner), saved.toString(), TTL);
        } catch (Exception e) {
            log.warn("스케치 디자인 저장 실패 (이번 그림은 그대로 그린다): {}", e.getMessage());
        }
    }

    private Optional<ArrayNode> design(Source s) {
        try {
            String mime = s.doodleMime() != null && s.doodleMime().contains("png") ? "image/png" : "image/jpeg";
            Map<String, Object> body = Map.of(
                    "model", visionModel,
                    "temperature", 0.9,
                    "response_format", Map.of("type", "json_object"),
                    "messages", List.of(
                            Map.of("role", "system", "content", ImagePromptV3.SKETCH_DESIGNER_V6),
                            Map.of("role", "user", "content", List.of(
                                    Map.of("type", "text", "text", ImagePromptV3.sketchNoteV6(s.origin(), s.faction(), s.inkTheme())),
                                    Map.of("type", "image_url", "image_url", Map.of("url", "data:image/png;base64," + Base64.getEncoder().encodeToString(s.babyPng()))),
                                    Map.of("type", "image_url", "image_url", Map.of("url", "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(s.doodle())))))));
            String json = openAiClient.post().uri("/v1/chat/completions")
                    .header("Authorization", "Bearer " + openAiApiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(body)
                    .retrieve().bodyToMono(String.class)
                    .timeout(Duration.ofSeconds(60))
                    .block();
            return parse(objectMapper, objectMapper.readTree(json).path("choices").path(0).path("message").path("content").asText(""));
        } catch (Exception e) {
            log.warn("스케치 디자인 실패 (기본 한 줄로 그린다): {}", e.getMessage());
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
                if (c.path("line").asText("").isBlank() || c.path("lineKo").asText("").isBlank()) continue;
                out.add(c);
            }
            return out.isEmpty() ? Optional.empty() : Optional.of(out);
        } catch (Exception e) {
            return Optional.empty();
        }
    }
}
