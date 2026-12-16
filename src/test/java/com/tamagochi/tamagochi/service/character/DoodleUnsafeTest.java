package com.tamagochi.tamagochi.service.character;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 부적절한 그림 거르기 (2026-12-16): 손그림 읽기 답의 unsafe 칸이 true 면 PhotoRejectedException("unsafe") 를 올리고,
 * 그 밖에는 전과 같다 (unsafe=false · 칸이 없으면 그대로, 주인공이 빈 답은 빈 값, 부르다 실패하면 빈 값). 모델은 부르지 않는다.
 */
class DoodleUnsafeTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private DoodleSubjectService service;

    @BeforeEach
    void setUp() {
        service = new DoodleSubjectService(mapper);
        ReflectionTestUtils.setField(service, "openAiApiKey", "test-key");
        ReflectionTestUtils.setField(service, "visionModel", "gpt-4.1-mini");
    }

    private String completion(String content) throws Exception {
        return "{\"choices\":[{\"message\":{\"content\":" + mapper.writeValueAsString(content) + "}}]}";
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

    @Test
    @DisplayName("parse: unsafe=true 면 PhotoRejectedException(unsafe) — ``` 로 감싼 답도")
    void unsafeThrows() throws Exception {
        String unsafe = "{\"subject\":\"a cat\",\"kind\":\"animal\",\"look\":\"x\",\"unsafe\":true}";
        assertThatThrownBy(() -> service.parse(completion(unsafe)))
                .isInstanceOf(PhotoRejectedException.class).hasMessage(PhotoRejectedException.PREFIX + "unsafe")
                .extracting("reason").isEqualTo("unsafe");
        assertThatThrownBy(() -> service.parse(completion("```json\n" + unsafe + "\n```"))).isInstanceOf(PhotoRejectedException.class);
    }

    @Test
    @DisplayName("parse: unsafe=false 이거나 칸이 없으면 전과 같다, 주인공이 빈 답은 빈 값")
    void safeAsBefore() throws Exception {
        assertThat(service.parse(completion("{\"subject\":\"a cat\",\"kind\":\"animal\",\"look\":\"x\",\"unsafe\":false}"))).get().extracting(DoodleSubject::subject).isEqualTo("a cat");
        assertThat(service.parse(completion("{\"subject\":\"a dog\",\"kind\":\"animal\"}"))).get().extracting(DoodleSubject::subject).isEqualTo("a dog");
        assertThat(service.parse(completion("{\"subject\":\"\",\"kind\":\"animal\",\"unsafe\":false}"))).isEmpty();
        assertThat(service.parse(completion("{\"kind\":\"abstract\"}"))).isEmpty();
    }

    @Test
    @DisplayName("describe: 거절은 삼키지 않고 올리고, 다른 실패(호출 실패 · 읽지 못하는 답)는 전처럼 빈 값")
    void describeRaisesOnlyRejection() throws Exception {
        respondWith(Mono.just(completion("{\"subject\":\"a cat\",\"kind\":\"animal\",\"unsafe\":true}")));
        assertThatThrownBy(() -> service.describe(new byte[]{1, 2, 3}, "image/png")).isInstanceOf(PhotoRejectedException.class);
        assertThatThrownBy(() -> service.describe(new byte[]{1, 2, 3}, "image/png", "고양이")).isInstanceOf(PhotoRejectedException.class);

        respondWith(Mono.just(completion("{\"subject\":\"a cat\",\"kind\":\"animal\",\"unsafe\":false}")));
        assertThat(service.describe(new byte[]{1, 2, 3}, "image/png")).isPresent();

        respondWith(Mono.error(new RuntimeException("timeout")));
        assertThat(service.describe(new byte[]{1, 2, 3}, "image/png")).isEmpty();

        respondWith(Mono.just("not json"));
        assertThat(service.describe(new byte[]{1, 2, 3}, "image/png")).isEmpty();
    }
}
