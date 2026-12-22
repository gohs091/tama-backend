package com.tamagochi.tamagochi.service.toss;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
@RequiredArgsConstructor
public class TossPromotionApi {

    private static final String BASE = "/api-partner/v1/apps-in-toss/promotion";
    private static final String ANON_KEY_HEADER = "x-anon-key";

    private final TossPartnerApiClient client;

    public record Response(String resultType, String errorCode, String reason, JsonNode success) {

        public boolean ok() {
            return "SUCCESS".equals(resultType);
        }

        public static Response parse(JsonNode root) {
            return new Response(
                    root.path("resultType").asText(""),
                    root.path("error").path("errorCode").asText(""),
                    root.path("error").path("reason").asText(""),
                    root.path("success"));
        }
    }

    public Response getKey() {
        return Response.parse(client.post(BASE + "/execute-promotion/get-key", Map.of()));
    }

    public Response execute(String anonKey, String promotionCode, String key, int amount) {
        return Response.parse(client.post(BASE + "/execute-promotion",
                Map.of("promotionCode", promotionCode, "key", key, "amount", amount),
                Map.of(ANON_KEY_HEADER, anonKey)));
    }

    public Response result(String anonKey, String promotionCode, String key) {
        return Response.parse(client.post(BASE + "/execution-result",
                Map.of("promotionCode", promotionCode, "key", key),
                Map.of(ANON_KEY_HEADER, anonKey)));
    }
}
