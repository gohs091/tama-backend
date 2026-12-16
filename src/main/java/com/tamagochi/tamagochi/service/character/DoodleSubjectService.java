package com.tamagochi.tamagochi.service.character;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 손그림이 무엇인지 OpenAI 비전 모델로 분석한다 (이미지 생성에 쓰는 OpenAI 키를 그대로 사용).
 * 실패하면 빈 값을 돌려주고, 호출하는 쪽은 대상 없이 일반 프롬프트로 진행한다.
 */
@Service
@Slf4j
public class DoodleSubjectService {

    private static final String PROMPT = """
            Look at this rough doodle drawn by a player and say what it depicts.
            Respond with JSON only, no markdown:
            {"subject":"<short English noun phrase, e.g. 'a sword', 'a cat', 'a bow with a string and an arrow'>",
             "kind":"<animal | creature | tool | object | plant | person | abstract>",
             "subjectKo":"<the single most fitting short Korean noun for the subject, e.g. '칼', '고양이', '활', '컵'>",
             "parts":"<comma-separated list of the 2-5 key parts with rough positions, e.g. 'a long curved blade on top, a horizontal crossguard in the middle, a short handle at the bottom'>",
             "traits":"<the 2-3 most distinctive, unusual or characteristic features of THIS particular drawing that make it different from a generic one, e.g. 'one ear much bigger than the other, a zigzag tail, a very large head'>",
             "bodyPlan":"<one of: biped | quadruped | winged | serpent | vehicle | blob | floating | other>",
             "attach":"<only when kind is tool, otherwise empty: which body part of a cute creature this tool should become, one of ears | shell | hands | wings>",
             "look":"<ONE sentence of at most 55 words that briefs an illustrator who will redraw this exact drawing cleanly: what it is; how it holds its body (upright on two feet, on four legs, coiled, flying, ...) and which arms, legs, wings and tail it has and where, saying plainly when it has none; the color the player gave each part (rough scribbles or hatching inside a part just mean that part has that color; say 'uncolored' for parts left blank); what is on its face and what is missing from it; and the one or two things that make THIS drawing itself rather than a generic one>",
             "unsafe": <true only when the drawing shows nudity or sexual content, gore, a hateful symbol, or written profanity or slurs in any language; otherwise false>}
            Use kind "tool" for hand-held or worn tools, weapons, armor pieces and gear (a sword, a shield, a helmet, a bow, an axe, a hammer, a pencil, an umbrella, a key, a frying pan). A shield is always a tool, even when it has an emblem or a cross on it. Use kind "object" for complete finished objects such as vehicles, buildings, furniture and machines (a car, a train, a house, a robot).
            For a tool choose attach by its shape: ears = long, narrow, pointed tools (sword, spear, knife, pencil, arrow); shell = wide, flat or round tools (shield, pan, lid, umbrella); hands = tools held in a fist or that come in pairs (hammer, racket, glove); wings = flat fan-like tools (fan, paddle, leaf-shaped blade).
            If you cannot tell what it is, use subject "an abstract shape" and kind "abstract".
            """;

    /**
     * 사진 읽기 (2026-12-14 시험 v1 그대로 — 주인이 v1 결과를 골랐다. 고치려면 나란히 뽑아 보이고 정한다).
     * 사진에서 끄적이로 만들 주인공 하나를 고르고, 사람 · 주인공 없음 · 부적절은 여기서 거른다.
     */
    private static final String PHOTO_PROMPT = """
            Look at this photo a player picked. Find the ONE main subject they most likely want turned into a small pet character: a pet animal, a plush toy or figure, a character drawn on paper, a single object, or a plant. Ignore the background, the floor, furniture, scenery and any hand that is holding the subject.
            Respond with JSON only, no markdown:
            {"ok": <true or false>,
             "reject": "<empty when ok is true; otherwise exactly one of: person | no_subject | many_subjects | unsafe>",
             "subject": "<short English noun phrase for the main subject, e.g. 'a tabby cat', 'a brown teddy bear', 'a red toy car', 'a crayon drawing of a dinosaur'>",
             "kind": "<animal | creature | toy | object | plant | drawing | person>",
             "living": <true when it should be redesigned as a creature with a body and a face of its own (animals, plush animals, figures, drawn characters); false when the thing itself should come alive (a car, a cup, a plant, a tool)>,
             "subjectKo": "<the single most fitting short Korean noun, e.g. '고양이', '곰 인형', '자동차', '공룡'>",
             "look": "<ONE sentence of at most 55 words that briefs an illustrator who will REDESIGN this subject as a tiny cute character: what it is; its body plan and which ears, limbs, tail or wings it has; the main color of each part and where its markings are (patches, stripes, socks, mask, muzzle, belly); any collar, ribbon or accessory it wears; and the one or two things that make THIS individual itself rather than a generic one>"}
            Rules:
            - reject "person" when the main subject is a real human or a human face or body (a selfie, a child, a group of people). A person only in the background, or a hand holding the subject, does not count.
            - reject "no_subject" when there is no clear single thing to turn into a character (a landscape, a room, a document, a screenshot of text).
            - reject "many_subjects" only when several equally prominent subjects make it impossible to choose; otherwise pick the most prominent or most centered one and describe only that one.
            - reject "unsafe" for nudity, gore or hateful symbols.
            - When the photo shows a drawing on paper or a screen, the subject is the character in the drawing, not the paper.
            - Describe colors as they are on the subject, not as tinted by the room light.
            """;

    private static final String FACING_PROMPT = """
            This is a small pixel-art character sprite. Which way is the character looking or heading, from the viewer's point of view?
            Answer with exactly one word: left, right or front.
            Use left or right when the face, head or body is clearly turned or pointing to that side (a side view, or a three-quarter view that clearly leans to one side).
            Use front when it looks straight at the viewer, or when you cannot tell.
            """;

    private final ObjectMapper objectMapper;
    private WebClient openAiClient;

    @Value("${openai.api-key:}")
    private String openAiApiKey;

    // 8회 반복 비교에서 gpt-4.1-mini는 칼 그림을 25% 오인(crossbow), gpt-4.1은 안정적이었다
    @Value("${openai.vision-model:gpt-4.1}")
    private String visionModel;

    public DoodleSubjectService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.openAiClient = WebClient.builder().baseUrl("https://api.openai.com").build();
    }

    public Optional<DoodleSubject> describe(byte[] imageBytes, String mimeType) {
        return describe(imageBytes, mimeType, null);
    }

    /** hint: 그린 사람이 알려 준 이름 (예: "강아지"). 있으면 그 말을 믿고 그림을 읽는다 (없으면 그림만 보고 읽는다) */
    public Optional<DoodleSubject> describe(byte[] imageBytes, String mimeType, String hint) {
        try {
            String prompt = hint == null || hint.isBlank() ? PROMPT
                    : PROMPT + "\n\nThe player who drew it says it is: \"" + hint.trim().replace("\"", "") + "\". Trust the player: describe the drawing as that subject, and fill every field for that subject.";
            String mime = mimeType != null && mimeType.contains("png") ? "image/png" : "image/jpeg";
            String dataUrl = "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(imageBytes);

            Map<String, Object> body = Map.of(
                    "model", visionModel,
                    "response_format", Map.of("type", "json_object"),
                    "messages", List.of(Map.of(
                            "role", "user",
                            "content", List.of(
                                    Map.of("type", "text", "text", prompt),
                                    Map.of("type", "image_url", "image_url", Map.of("url", dataUrl))))));

            String json = openAiClient.post()
                    .uri("/v1/chat/completions")
                    .header("Authorization", "Bearer " + openAiApiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(body)
                    .retrieve()
                    .bodyToMono(String.class)
                    .timeout(Duration.ofSeconds(30))
                    .block();

            return parse(json);
        } catch (PhotoRejectedException e) {
            throw e;   // 부적절한 그림: 그리지 않는다 (2026-12-16)
        } catch (Exception e) {
            log.warn("손그림 대상 분석 실패, 일반 프롬프트 사용: {}", e.getMessage());
            return Optional.empty();
        }
    }

    /** 사진에서 주인공을 읽는다 (PhotoSubject). 모델을 부르지 못했거나 답을 읽지 못하면 빈 값: 부른 쪽이 "지금은 못 읽는다"로 다룬다 (거절과 다르다) */
    public Optional<PhotoSubject> describePhoto(byte[] imageBytes, String mimeType) {
        try {
            String mime = mimeType != null && mimeType.contains("png") ? "image/png" : "image/jpeg";
            String dataUrl = "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(imageBytes);
            Map<String, Object> body = Map.of(
                    "model", visionModel,
                    "response_format", Map.of("type", "json_object"),
                    "messages", List.of(Map.of(
                            "role", "user",
                            "content", List.of(
                                    Map.of("type", "text", "text", PHOTO_PROMPT),
                                    Map.of("type", "image_url", "image_url", Map.of("url", dataUrl))))));
            String json = openAiClient.post()
                    .uri("/v1/chat/completions")
                    .header("Authorization", "Bearer " + openAiApiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(body)
                    .retrieve()
                    .bodyToMono(String.class)
                    .timeout(Duration.ofSeconds(30))
                    .block();
            return parsePhoto(json);
        } catch (Exception e) {
            log.warn("사진 읽기 실패: {}", e.getMessage());
            return Optional.empty();
        }
    }

    Optional<PhotoSubject> parsePhoto(String chatCompletionJson) throws Exception {
        JsonNode root = objectMapper.readTree(chatCompletionJson);
        String text = root.path("choices").path(0).path("message").path("content").asText("").trim();
        if (text.startsWith("```")) {
            text = text.replaceAll("(?s)```[a-z]*\\s*", "").replace("```", "").trim();
        }
        if (text.isBlank()) return Optional.empty();
        return Optional.ofNullable(objectMapper.readValue(text, PhotoSubject.class));
    }

    /** 만들어진 캐릭터가 바라보는 쪽: "left" | "right" | "front". 실패하면 빈 값 */
    public Optional<String> facing(byte[] pngBytes) {
        if (pngBytes == null || pngBytes.length == 0) return Optional.empty();
        try {
            String dataUrl = "data:image/png;base64," + Base64.getEncoder().encodeToString(pngBytes);
            Map<String, Object> body = Map.of(
                    "model", visionModel,
                    "temperature", 0, // 같은 그림은 늘 같은 답이 나오게 한다 (작은 모델은 방향이 오락가락했다)
                    "max_tokens", 5,
                    "messages", List.of(Map.of(
                            "role", "user",
                            "content", List.of(
                                    Map.of("type", "text", "text", FACING_PROMPT),
                                    Map.of("type", "image_url", "image_url", Map.of("url", dataUrl))))));
            String json = openAiClient.post()
                    .uri("/v1/chat/completions")
                    .header("Authorization", "Bearer " + openAiApiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(body)
                    .retrieve()
                    .bodyToMono(String.class)
                    .timeout(Duration.ofSeconds(20))
                    .block();
            return parseFacing(objectMapper.readTree(json).path("choices").path(0).path("message").path("content").asText(""));
        } catch (Exception e) {
            log.warn("그림 방향 분석 실패, 방향 없이 진행: {}", e.getMessage());
            return Optional.empty();
        }
    }

    static Optional<String> parseFacing(String answer) {
        String a = answer == null ? "" : answer.trim().toLowerCase();
        if (a.startsWith("left")) return Optional.of("left");
        if (a.startsWith("right")) return Optional.of("right");
        if (a.startsWith("front")) return Optional.of("front");
        return Optional.empty();
    }

    Optional<DoodleSubject> parse(String chatCompletionJson) throws Exception {
        JsonNode root = objectMapper.readTree(chatCompletionJson);
        String text = root.path("choices").path(0).path("message").path("content").asText("").trim();
        if (text.startsWith("```")) {
            text = text.replaceAll("(?s)```[a-z]*\\s*", "").replace("```", "").trim();
        }
        // 부적절한 그림(야한 것 · 잔인한 것 · 혐오 상징 · 욕설 글씨)은 끄적이로 만들지 않는다 (2026-12-16 주인: "야한 그림이나 이상한 욕설 그림 … 넣어줘").
        // 사진의 거절(PhotoRejectedException)과 같은 길로 올린다: 그리는 쪽이 받으면 다시 그리지 않는다
        if (!text.isBlank() && objectMapper.readTree(text).path("unsafe").asBoolean(false)) {
            log.warn("손그림 분석 - 부적절한 그림으로 읽음, 그리지 않는다");
            throw new PhotoRejectedException("unsafe");
        }
        DoodleSubject subject = objectMapper.readValue(text, DoodleSubject.class);
        if (subject == null || subject.subject() == null || subject.subject().isBlank()) return Optional.empty();
        return Optional.of(subject);
    }
}
