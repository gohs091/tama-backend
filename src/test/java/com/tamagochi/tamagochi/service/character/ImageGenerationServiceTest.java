package com.tamagochi.tamagochi.service.character;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.util.Base64;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ImageGenerationServiceTest {

    private ImageGenerationService service;

    @BeforeEach
    void setUp() {
        service = new ImageGenerationService(new ObjectMapper());
        ReflectionTestUtils.setField(service, "stabilityApiKey", "test-key");
    }

    @Test
    @DisplayName("존재하지 않는 jobId 조회 시 FAILED 반환")
    void getJob_unknownId_returnsFailed() {
        ImageJobResult result = service.getJob("non-existent-job");
        assertThat(result.getStatus()).isEqualTo("FAILED");
        assertThat(result.getError()).isEqualTo("Job not found");
    }

    @Test
    @DisplayName("storeJob → getJob 라운드트립")
    void storeAndGet_roundTrip() {
        String jobId = "job-123";
        service.storeJob(jobId, ImageJobResult.done("data:image/jpeg;base64,abc"));
        ImageJobResult result = service.getJob(jobId);
        assertThat(result.getStatus()).isEqualTo("DONE");
        assertThat(result.getImageDataUrl()).isEqualTo("data:image/jpeg;base64,abc");
    }

    @Test
    @DisplayName("Stability AI 호출 실패 시 jobStore에 FAILED 저장")
    void generateAsync_apiError_storesFailed() {
        ReflectionTestUtils.setField(service, "stabilityApiKey", "invalid-key-test");
        String base64 = Base64.getEncoder().encodeToString(new byte[]{1, 2, 3});
        String jobId = "fail-job";

        WebClient mockWebClient = buildMockWebClient(null);
        ReflectionTestUtils.setField(service, "webClient", mockWebClient);

        service.generateAsync(jobId, base64, "nature-spirits");

        ImageJobResult result = service.getJob(jobId);
        assertThat(result.getStatus()).isEqualTo("FAILED");
    }

    @Test
    @DisplayName("Stability AI 정상 응답 시 jobStore에 DONE 저장")
    void generateAsync_successResponse_storesDone() {
        byte[] fakeImageBytes = "fake-jpeg-data".getBytes();
        WebClient mockWebClient = buildMockWebClient(fakeImageBytes);
        ReflectionTestUtils.setField(service, "webClient", mockWebClient);

        String base64 = Base64.getEncoder().encodeToString(new byte[]{1, 2, 3});
        String jobId = "success-job";

        service.generateAsync(jobId, base64, "dragons-roar");

        ImageJobResult result = service.getJob(jobId);
        assertThat(result.getStatus()).isEqualTo("DONE");
        assertThat(result.getImageDataUrl()).startsWith("data:image/png;base64,");
    }

    @Test
    @DisplayName("imageUrl·imageBase64 모두 null이면 즉시 FAILED")
    void generateEvolvedAsync_noInput_storesFailed() {
        String jobId = "evolved-no-input";
        service.generateEvolvedAsync(jobId, null, null, "virus-busters", "adult");
        ImageJobResult result = service.getJob(jobId);
        assertThat(result.getStatus()).isEqualTo("FAILED");
        assertThat(result.getError()).contains("imageUrl");
    }

    @Test
    @DisplayName("stage=adult 정상 응답 시 DONE 저장")
    void generateEvolvedAsync_adultStage_storesDone() {
        byte[] fakeImageBytes = "fake-adult-jpeg".getBytes();
        WebClient mockWebClient = buildMockWebClient(fakeImageBytes);
        ReflectionTestUtils.setField(service, "webClient", mockWebClient);

        String base64 = Base64.getEncoder().encodeToString(new byte[]{10, 20, 30});
        String jobId = "evolved-adult";

        service.generateEvolvedAsync(jobId, null, base64, "metal-empire", "adult");

        ImageJobResult result = service.getJob(jobId);
        assertThat(result.getStatus()).isEqualTo("DONE");
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private WebClient buildMockWebClient(byte[] responseBody) {
        WebClient mockClient = mock(WebClient.class);
        WebClient.RequestBodyUriSpec uriSpec = mock(WebClient.RequestBodyUriSpec.class);
        WebClient.RequestBodySpec bodySpec = mock(WebClient.RequestBodySpec.class);
        WebClient.RequestHeadersSpec headersSpec = mock(WebClient.RequestHeadersSpec.class);
        WebClient.ResponseSpec responseSpec = mock(WebClient.ResponseSpec.class);

        when(mockClient.post()).thenReturn(uriSpec);
        when(uriSpec.uri(anyString())).thenReturn(bodySpec);
        when(bodySpec.header(any(), any())).thenReturn(bodySpec);
        when(bodySpec.contentType(any())).thenReturn(bodySpec);
        when(bodySpec.body(any())).thenReturn(headersSpec);
        when(headersSpec.header(any(), any())).thenReturn(headersSpec);
        when(headersSpec.retrieve()).thenReturn(responseSpec);
        when(responseSpec.bodyToMono(byte[].class)).thenReturn(
                responseBody != null ? Mono.just(responseBody) : Mono.empty()
        );
        return mockClient;
    }
}
