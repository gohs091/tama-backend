package com.tamagochi.tamagochi.controller.membership;

import com.fasterxml.jackson.databind.JsonNode;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.membership.PainterMembershipService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequiredArgsConstructor
@Slf4j
public class MembershipController {

    private final PainterMembershipService membershipService;
    private final UserIdentity userIdentity;

    @GetMapping("/api/membership/{tossUserId}")
    public ResponseEntity<?> status(@PathVariable String tossUserId) {
        return ResponseEntity.ok(membershipService.status(userIdentity.resolve(tossUserId)));
    }

    @Data
    public static class GrantRequest {
        private String tossUserId;
        private String orderId;
        private String sku;
    }

    @PostMapping("/api/membership/grant")
    public ResponseEntity<?> grant(@RequestBody GrantRequest request) {
        return ResponseEntity.ok(membershipService.grant(userIdentity.resolve(request.getTossUserId()), request.getOrderId(), request.getSku()));
    }

    @PostMapping("/api/iap-webhook")
    public ResponseEntity<?> webhook(@RequestBody JsonNode body) {
        try {
            membershipService.onWebhook(body);
        } catch (Exception e) {
            log.error("토스 웹훅 처리 실패 - {}", body, e);
        }
        return ResponseEntity.ok(Map.of("result", "ok"));
    }
}
