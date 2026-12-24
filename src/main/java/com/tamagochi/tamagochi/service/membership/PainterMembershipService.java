package com.tamagochi.tamagochi.service.membership;

import com.fasterxml.jackson.databind.JsonNode;
import com.tamagochi.tamagochi.domain.membership.PainterMembership;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.membership.PainterMembershipRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.point.IapOrderVerifier;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class PainterMembershipService {
    public record Plan(String name, Duration cycle, int priceWon) {
    }

    public static final Map<String, Plan> PLANS = Map.of(
            "sub.p7f.mw56h3ji.8ad5fe2662", new Plan("화가 회원 1주", Duration.ofDays(7), 1980),
            "sub.p7f.mw56ho1e.a5eb9fb7a6", new Plan("화가 회원 1달", Duration.ofDays(30), 4950));

    private final PainterMembershipRepository repository;
    private final TamagotchiRepository tamagotchiRepository;
    private final IapOrderVerifier orderVerifier;
    private final Clock clock;

    public record Status(boolean painter, String sku, LocalDateTime expiresAt, boolean autoRenew) {
        public static final Status NONE = new Status(false, null, null, false);
    }

    public boolean isPainter(Long userId) {
        return current(userId).isPresent();
    }

    public Status status(User user) {
        return current(user.getId())
                .map(m -> new Status(true, m.getSku(), m.getExpiresAt(), m.isAutoRenew()))
                .orElse(Status.NONE);
    }

    private Optional<PainterMembership> current(Long userId) {
        if (userId == null) return Optional.empty();
        LocalDateTime now = LocalDateTime.now(clock);
        return repository.findByUserIdOrderByCreatedAtDesc(userId).stream().filter(m -> m.isAccessible(now)).findFirst();
    }

    @Transactional
    public Status grant(User user, String orderId, String sku) {
        if (orderId == null || orderId.isBlank()) throw new IllegalArgumentException("주문 번호가 필요해요.");
        Plan plan = PLANS.get(sku);
        if (plan == null) throw new IllegalArgumentException("화가 회원 상품이 아니에요.");
        Duration cycle = plan.cycle();
        Optional<PainterMembership> existing = repository.findByOrderId(orderId);
        if (existing.isPresent()) {
            if (!existing.get().getUserId().equals(user.getId())) throw new IllegalStateException("다른 사람의 주문이에요.");
            return status(user);
        }
        if (!orderVerifier.isPaid(orderId, sku)) throw new IllegalStateException("결제를 확인하지 못했어요. 잠시 뒤에 다시 해 주세요.");
        LocalDateTime now = LocalDateTime.now(clock);
        repository.save(PainterMembership.start(user.getId(), orderId, sku, now, now.plus(cycle)));
        log.info("화가 회원 시작 - user={}, order={}, sku={}", user.getId(), orderId, sku);
        return status(user);
    }

    @Transactional
    public void onWebhook(JsonNode body) {
        String type = body.path("eventType").asText("");
        if (!"subscription.status_changed".equals(type)) {
            log.info("토스 웹훅 - {}", type);
            return;
        }
        String orderId = body.path("orderId").asText("");
        JsonNode cur = body.path("subscription").path("current");
        String status = cur.path("status").asText("");
        Optional<PainterMembership> found = repository.findByOrderId(orderId);
        if (found.isEmpty()) {
            log.warn("토스 웹훅 - 모르는 주문 order={}, reason={}, status={}", orderId, body.path("changeReason").asText(), status);
            return;
        }
        PainterMembership m = found.get();
        LocalDateTime now = LocalDateTime.now(clock);
        m.apply(status, cur.path("accessGranted").asBoolean(false), parseTime(cur.path("expiresAt")), cur.path("autoRenew").asBoolean(false), now);
        log.info("화가 회원 상태 - user={}, order={}, reason={}, status={}, access={}, expiresAt={}",
                m.getUserId(), orderId, body.path("changeReason").asText(), status, m.isAccessGranted(), m.getExpiresAt());
        if ("REVOKED".equals(status)) revokeBenefits(m.getUserId());
    }

    private void revokeBenefits(Long userId) {
        tamagotchiRepository.findActiveByUserId(userId).ifPresent(Tamagotchi::revokeMemberSleepImages);
    }

    static LocalDateTime parseTime(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode() || node.asText().isBlank()) return null;
        try {
            return LocalDateTime.parse(node.asText());
        } catch (Exception e) {
            return null;
        }
    }
}
