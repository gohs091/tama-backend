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

/**
 * 환불 처리용 관리자 엔드포인트. 화면은 /admin/refunds.html (src/main/resources/static/admin/refunds.html) 이 이 API 를 부른다.
 * <ul>
 *   <li>GET  /api/admin/refunds/orders?orderId= | code= | nickname= : 주문을 찾아 산 것이 남아 있는지 보여 준다</li>
 *   <li>GET  /api/admin/refunds/orders/{orderId}/toss-status : 토스에 그 주문의 지금 상태를 묻는다</li>
 *   <li>POST /api/admin/refunds/orders/{orderId}/reclaim : 환불이 끝난 주문의 잉크를 거둔다</li>
 *   <li>GET  /api/admin/refunds/recent?days=30 : 최근 주문 (토스에 묻지 않는다)</li>
 *   <li>POST /api/admin/refunds/scan?days=14 : 최근 주문 가운데 환불이 끝났는데 아직 거두지 않은 것을 찾는다</li>
 * </ul>
 * ADMIN_KEY가 있어야 만들어지고 X-Admin-Key 헤더가 맞아야 한다.
 */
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
        /** 거둘 양. 비우면 그 주문이 준 만큼 */
        private Integer amount;
        /** 로그에 남길 메모 (예: 콘솔에서 환불 승인한 날짜) */
        private String note;
        /** true 면 토스 상태가 REFUNDED 가 아니어도 거둔다 */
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
