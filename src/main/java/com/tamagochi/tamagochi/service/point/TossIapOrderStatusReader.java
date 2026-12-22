package com.tamagochi.tamagochi.service.point;

import com.fasterxml.jackson.databind.JsonNode;
import com.tamagochi.tamagochi.service.toss.TossPartnerApiClient;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tamagotchi.iap.verify", havingValue = "toss", matchIfMissing = true)
public class TossIapOrderStatusReader implements IapOrderStatusReader {

    private static final String ORDER_STATUS_PATH = "/api-partner/v1/apps-in-toss/order/get-order-status";

    private final TossPartnerApiClient tossClient;

    @Override
    public boolean enabled() {
        return true;
    }

    @Override
    public IapOrderStatus read(String orderId) {
        return parse(orderId, tossClient.post(ORDER_STATUS_PATH, Map.of("orderId", orderId)));
    }

    static IapOrderStatus parse(String orderId, JsonNode root) {
        if (!"SUCCESS".equals(root.path("resultType").asText())) {
            JsonNode error = root.path("error");
            String reason = text(error.path("reason"));
            if (reason == null) reason = text(error.path("errorCode"));
            return new IapOrderStatus(orderId, "ERROR", null, null, reason == null ? "토스가 실패로 응답했어요." : reason, true);
        }
        JsonNode success = root.path("success");
        String status = text(success.path("status"));
        return new IapOrderStatus(orderId, status == null ? "ERROR" : status, text(success.path("sku")),
                text(success.path("statusDeterminedAt")), text(success.path("reason")), true);
    }

    private static String text(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) return null;
        String s = node.asText();
        return s.isBlank() ? null : s;
    }
}
