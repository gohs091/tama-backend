package com.tamagochi.tamagochi.service.character;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 사진 → 끄적이 (2026-12-14): 사진에서 읽은 주인공(PhotoSubject)으로 만들 수 있는지 · 읽기 답 풀기 · 그림 프롬프트의 두 갈래.
 * 모델은 부르지 않는다 (가짜 WebClient). 스프링 문맥 없이 돈다.
 */
class PhotoSubjectTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private DoodleSubjectService service;

    @BeforeEach
    void setUp() {
        service = new DoodleSubjectService(mapper);
        ReflectionTestUtils.setField(service, "openAiApiKey", "test-key");
        ReflectionTestUtils.setField(service, "visionModel", "gpt-4.1");
    }

    private String completion(String content) throws Exception {
        return "{\"choices\":[{\"message\":{\"content\":" + mapper.writeValueAsString(content) + "}}]}";
    }

    private static PhotoSubject subject(boolean ok, String reject, String kind, Boolean living, String look) {
        return new PhotoSubject(ok, reject, "a tabby cat", kind, living, "고양이", look);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void respondWith(Mono<String> response) {
        WebClient client = mock(WebClient.class);
        WebClient.RequestBodyUriSpec uriSpec = mock(WebClient.RequestBodyUriSpec.class);
        WebClient.RequestBodySpec bodySpec = mock(WebClient.RequestBodySpec.class);
        WebClient.RequestHeadersSpec headersSpec = mock(WebClient.RequestHeadersSpec.class);
        WebClient.ResponseSpec responseSpec = mock(WebClient.ResponseSpec.class);
        when(client.post()).thenReturn(uriSpec);
        when(uriSpec.uri(anyString())).thenReturn(bodySpec);
        when(bodySpec.header(any(), any())).thenReturn(bodySpec);
        when(bodySpec.contentType(any())).thenReturn(bodySpec);
        when(bodySpec.bodyValue(any())).thenReturn(headersSpec);
        when(headersSpec.retrieve()).thenReturn(responseSpec);
        when(responseSpec.bodyToMono(String.class)).thenReturn(response);
        ReflectionTestUtils.setField(service, "openAiClient", client);
    }

    // ── PhotoSubject ──

    @Test
    @DisplayName("쓸 수 있는 사진: ok · 사람 아님 · subject 와 look 이 있다. 까닭은 null, 이름은 한글 이름")
    void usable() {
        PhotoSubject p = subject(true, "", "animal", true, "an orange tabby with white socks");
        assertThat(p.usable()).isTrue();
        assertThat(p.rejectReason()).isNull();
        assertThat(p.species()).isEqualTo("고양이");
        assertThat(new PhotoSubject(true, "", "a cup", "object", false, "  ", "a cup").species()).isNull();
    }

    @Test
    @DisplayName("거절: ok=false 면 읽기가 준 까닭(소문자 · 공백 정리), 까닭이 비었으면 no_subject")
    void rejectedByReader() {
        assertThat(subject(false, " Many_Subjects ", "animal", true, "x").rejectReason()).isEqualTo("many_subjects");
        assertThat(subject(false, "unsafe", "animal", true, "x").usable()).isFalse();
        assertThat(subject(false, null, "animal", true, "x").rejectReason()).isEqualTo("no_subject");
        assertThat(subject(false, " ", "animal", true, "x").rejectReason()).isEqualTo("no_subject");
    }

    @Test
    @DisplayName("kind=person 이면 ok=true 로 와도 쓰지 않는다 (까닭 person, 대소문자 무시)")
    void personEvenIfOk() {
        PhotoSubject p = subject(true, "", "Person", true, "a smiling child");
        assertThat(p.usable()).isFalse();
        assertThat(p.rejectReason()).isEqualTo("person");
    }

    @Test
    @DisplayName("look 이나 subject 가 비었으면 쓰지 않는다 (그릴 말이 없다)")
    void emptyLook() {
        assertThat(subject(true, "", "animal", true, "  ").usable()).isFalse();
        assertThat(subject(true, "", "animal", true, null).rejectReason()).isEqualTo("no_subject");
        assertThat(new PhotoSubject(true, "", " ", "animal", true, "고양이", "a cat").usable()).isFalse();
    }

    @Test
    @DisplayName("living 이 없으면(null) 생물로 다룬다, false 면 물건")
    void livingDefault() {
        assertThat(subject(true, "", "animal", null, "x").isLiving()).isTrue();
        assertThat(subject(true, "", "animal", true, "x").isLiving()).isTrue();
        assertThat(subject(true, "", "object", false, "x").isLiving()).isFalse();
    }

    // ── DoodleSubjectService.parsePhoto ──

    @Test
    @DisplayName("읽기 답(JSON)을 PhotoSubject 로 푼다 (모르는 칸은 무시)")
    void parsesPlainJson() throws Exception {
        Optional<PhotoSubject> p = service.parsePhoto(completion(
                "{\"ok\":true,\"reject\":\"\",\"subject\":\"a beagle\",\"kind\":\"animal\",\"living\":true,\"subjectKo\":\"강아지\",\"look\":\"a beagle with brown ears\",\"extra\":1}"));
        assertThat(p).isPresent();
        assertThat(p.get().subject()).isEqualTo("a beagle");
        assertThat(p.get().living()).isTrue();
        assertThat(p.get().species()).isEqualTo("강아지");
        assertThat(p.get().usable()).isTrue();
    }

    @Test
    @DisplayName("```json 으로 감싼 답도 푼다")
    void parsesFenced() throws Exception {
        Optional<PhotoSubject> p = service.parsePhoto(completion(
                "```json\n{\"ok\":false,\"reject\":\"person\",\"subject\":\"a child\",\"kind\":\"person\",\"living\":true,\"subjectKo\":\"사람\",\"look\":\"x\"}\n```"));
        assertThat(p).isPresent();
        assertThat(p.get().rejectReason()).isEqualTo("person");
    }

    @Test
    @DisplayName("빈 답은 빈 값 (거절이 아니라 '읽지 못함')")
    void emptyAnswer() throws Exception {
        assertThat(service.parsePhoto(completion(""))).isEmpty();
        assertThat(service.parsePhoto(completion("   "))).isEmpty();
        assertThat(service.parsePhoto("{\"choices\":[]}")).isEmpty();
    }

    @Test
    @DisplayName("describePhoto: 모델 답을 풀어 돌려주고, 부르다 실패하면 빈 값 (예외를 던지지 않는다)")
    void describePhoto() throws Exception {
        respondWith(Mono.just(completion("{\"ok\":true,\"subject\":\"a hamster\",\"kind\":\"animal\",\"living\":true,\"subjectKo\":\"햄스터\",\"look\":\"a golden hamster\"}")));
        assertThat(service.describePhoto(new byte[]{1, 2, 3}, "image/jpeg")).get().extracting(PhotoSubject::subject).isEqualTo("a hamster");

        respondWith(Mono.error(new RuntimeException("timeout")));
        assertThat(service.describePhoto(new byte[]{1, 2, 3}, "image/png")).isEmpty();

        respondWith(Mono.just("not json"));
        assertThat(service.describePhoto(new byte[]{1, 2, 3}, "image/png")).isEmpty();
    }

    // ── ImagePromptV3.photoBaby ──

    @Test
    @DisplayName("생물 갈래: subject · look 이 들어가고, 정면 금지 · 오른쪽 · 투명 배경 문장이 있다. 물건 갈래 문장은 없다")
    void promptLiving() {
        String s = ImagePromptV3.photoBaby(new PhotoSubject(true, "", "a beagle", "animal", true, "강아지", "a beagle with brown ears and a red collar"));
        assertThat(s).contains("Image 3 is a photo a player picked: a beagle.")
                .contains("What it looks like: a beagle with brown ears and a red collar")
                .contains("Do NOT draw a front view")
                .contains("toward the RIGHT")
                .contains("transparent background")
                .doesNotContain("It stays a thing");
        assertThat(s.trim()).endsWith("no other characters.");
        assertThat(s).contains("Single character centered, full body, filling about 70% of the frame, transparent background");
    }

    @Test
    @DisplayName("물건 갈래(living=false): 앞쪽 끝의 작은 얼굴 · 팔다리 없음 · 투명 배경. 생물 갈래 문장은 없다")
    void promptObject() {
        String s = ImagePromptV3.photoBaby(new PhotoSubject(true, "", "a red toy car", "toy", false, "자동차", "a small red car with black wheels"));
        assertThat(s).contains("Image 3 is a photo a player picked: a red toy car.")
                .contains("What it looks like: a small red car with black wheels")
                .contains("It stays a thing: no arms, no legs")
                .contains("small simple face at its FRONT end")
                .contains("transparent background")
                .doesNotContain("Do NOT draw a front view")
                .doesNotContain("a big head, a small body");
        assertThat(s).contains("Single character centered, the whole thing visible, filling about 70% of the frame, transparent background");
        // living 이 없으면 생물 갈래
        assertThat(ImagePromptV3.photoBaby(new PhotoSubject(true, "", "a plush bear", "toy", null, "곰 인형", "a brown bear"))).contains("Do NOT draw a front view");
    }
}
