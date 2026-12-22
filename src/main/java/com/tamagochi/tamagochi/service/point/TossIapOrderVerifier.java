package com.tamagochi.tamagochi.service.point;

import com.fasterxml.jackson.databind.JsonNode;
import com.tamagochi.tamagochi.service.toss.TossPartnerApiClient;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tamagotchi.iap.verify", havingValue = "toss", matchIfMissing = true)
public class TossIapOrderVerifier implements IapOrderVerifier {

    private static final String ORDER_STATUS_PATH = "/api-partner/v1/apps-in-toss/order/get-order-status";
    private static final Set<String> PAID_STATUSES = Set.of("PAYMENT_COMPLETED", "PURCHASED");

    private final TossPartnerApiClient tossClient;

    @Override
    public boolean isPaid(String orderId, String sku) {
        return isPaidResponse(tossClient.post(ORDER_STATUS_PATH, Map.of("orderId", orderId)), sku);
    }

    static boolean isPaidResponse(JsonNode root, String sku) {
        if (!"SUCCESS".equals(root.path("resultType").asText())) return false;
        JsonNode success = root.path("success");
        return PAID_STATUSES.contains(success.path("status").asText())
                && sku.equals(success.path("sku").asText());
    }
}
