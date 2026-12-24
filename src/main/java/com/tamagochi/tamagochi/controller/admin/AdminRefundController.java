package com.tamagochi.tamagochi.controller.admin;

import com.tamagochi.tamagochi.exception.ForbiddenException;
import com.tamagochi.tamagochi.service.refund.RefundAdminService;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@RestController
@RequestMapping("/api/admin/refunds")
@RequiredArgsConstructor
@ConditionalOnExpression("!'${tamagotchi.admin.key:}'.isEmpty()")
public class AdminRefundController {

    private final RefundAdminService refunds;

    @Value("${tamagotchi.admin.key:}")
    private String adminKey;

    @Getter
    @NoArgsConstructor
    public static class ReclaimRequest {
        private Integer amount;
        private String note;
        private Boolean force;
    }

    @GetMapping("/orders")
    public ResponseEntity<?> orders(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                    @RequestParam(required = false) String orderId,
                                    @RequestParam(required = false) String code,
                                    @RequestParam(required = false) String nickname) {
        check(key);
        return ResponseEntity.ok(refunds.lookup(orderId, code, nickname));
    }

    @GetMapping("/orders/{orderId}/toss-status")
    public ResponseEntity<?> tossStatus(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                        @PathVariable String orderId) {
        check(key);
        return ResponseEntity.ok(refunds.tossStatus(orderId));
    }

    @PostMapping("/orders/{orderId}/reclaim")
    public ResponseEntity<?> reclaim(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                     @PathVariable String orderId,
                                     @RequestBody(required = false) ReclaimRequest request) {
        check(key);
        ReclaimRequest r = request == null ? new ReclaimRequest() : request;
        return ResponseEntity.ok(refunds.reclaim(orderId, r.getAmount(), r.getNote(), Boolean.TRUE.equals(r.getForce())));
    }

    @GetMapping("/recent")
    public ResponseEntity<?> recent(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                    @RequestParam(defaultValue = "30") int days) {
        check(key);
        return ResponseEntity.ok(refunds.recent(days));
    }

    @PostMapping("/scan")
    public ResponseEntity<?> scan(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                  @RequestParam(defaultValue = "14") int days) {
        check(key);
        return ResponseEntity.ok(refunds.scan(days));
    }

    private void check(String key) {
        if (key == null || !MessageDigest.isEqual(key.getBytes(StandardCharsets.UTF_8), adminKey.getBytes(StandardCharsets.UTF_8))) {
            throw new ForbiddenException("관리자 키가 필요해요.");
        }
    }
}
