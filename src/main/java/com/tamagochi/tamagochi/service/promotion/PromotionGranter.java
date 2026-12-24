package com.tamagochi.tamagochi.service.promotion;

import com.tamagochi.tamagochi.domain.promotion.PromotionGrant;
import com.tamagochi.tamagochi.domain.promotion.PromotionGrantStatus;
import com.tamagochi.tamagochi.repository.promotion.PromotionGrantRepository;
import com.tamagochi.tamagochi.service.toss.TossPromotionApi;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Service
@Slf4j
public class PromotionGranter {
    private static final Set<String> PERMANENT_ERRORS =
            Set.of("4000", "4010", "4034", "4100", "4105", "4108", "4109", "4112", "4114");
    private static final String ALREADY_GRANTED = "4113";
    private static final String TOSS_USER_PREFIX = "toss_";

    private static final Duration RETRY_AFTER = Duration.ofSeconds(20);
    private static final Duration POLL_AFTER = Duration.ofSeconds(10);
    private static final Duration SENDING_STUCK_AFTER = Duration.ofMinutes(2);

    private final PromotionGrantRepository repository;
    private final TossPromotionApi api;
    private final Clock clock;
    private final String promotionCode;
    private final boolean trainingPays;
    private final String evolutionCode;
    private final boolean evolutionPays;

    public PromotionGranter(PromotionGrantRepository repository, TossPromotionApi api, Clock clock,
                            @Value("${tamagotchi.promotion.mode:off}") String mode,
                            @Value("${tamagotchi.promotion.code:}") String promotionCode,
                            @Value("${tamagotchi.promotion.evolution.mode:off}") String evolutionMode,
                            @Value("${tamagotchi.promotion.evolution.code:}") String evolutionCode) {
        this.repository = repository;
        this.api = api;
        this.clock = clock;
        this.promotionCode = promotionCode == null ? "" : promotionCode.trim();
        this.trainingPays = "grant".equalsIgnoreCase(mode == null ? "" : mode.trim());
        this.evolutionCode = evolutionCode == null ? "" : evolutionCode.trim();
        this.evolutionPays = "grant".equalsIgnoreCase(evolutionMode == null ? "" : evolutionMode.trim());
    }

    public boolean isConfigured() {
        return !promotionCode.isBlank();
    }

    private boolean anyConfigured() {
        return (isConfigured() && (trainingPays || isTestCode())) || (!evolutionCode.isBlank() && (evolutionPays || isEvolutionTestCode()));
    }

    private boolean payable(PromotionGrant grant) {
        return grant.isEvolution() ? !evolutionCode.isBlank() && (evolutionPays || (isEvolutionTestCode() && grant.isAdminTest())) : isConfigured() && (trainingPays || isTestCode());
    }

    private String codeFor(PromotionGrant grant) {
        return grant.isEvolution() ? evolutionCode : promotionCode;
    }

    public boolean isTestCode() {
        return promotionCode.startsWith("TEST_");
    }

    public boolean isEvolutionConfigured() {
        return !evolutionCode.isBlank();
    }

    public boolean isEvolutionTestCode() {
        return evolutionCode.startsWith("TEST_");
    }

    public void grant(Long grantId) {
        if (!anyConfigured()) {
            log.error("프로모션 코드(tamagotchi.promotion.code)가 없어 지급하지 않습니다. grantId: {}", grantId);
            return;
        }
        if (repository.claim(grantId, PromotionGrantStatus.RECORDED, PromotionGrantStatus.SENDING, now()) == 0) {
            return;
        }
        PromotionGrant grant = repository.findWithUserById(grantId).orElse(null);
        if (grant == null) return;
        if (!payable(grant)) {
            log.warn("{} 프로모션 지급이 꺼져 있어 미룹니다. grantId: {}", grant.isEvolution() ? "진화" : "트레이닝", grantId);
            repository.claim(grantId, PromotionGrantStatus.SENDING, PromotionGrantStatus.RECORDED, now());
            return;
        }
        String code = codeFor(grant);
        if (grant.isAdminTest() && !code.startsWith("TEST_")) {
            log.error("관리자 테스트 지급은 TEST_ 코드로만 보낼 수 있어요. grantId: {}", grantId);
            grant.markFailed("관리자 테스트 지급은 TEST_ 코드로만 보낼 수 있어요");
            repository.save(grant);
            return;
        }

        String anonKey = anonKeyOf(grant);
        if (anonKey == null) {
            grant.markFailed("토스 사용자가 아니어서 지급할 수 없어요");
            repository.save(grant);
            return;
        }

        try {
            if (grant.getGrantKey() == null) {
                TossPromotionApi.Response key = api.getKey();
                if (!key.ok()) {
                    fail(grant, "get-key", key);
                    return;
                }
                grant.saveGrantKey(key.success().path("key").asText());
                repository.save(grant);
            }
            TossPromotionApi.Response executed = api.execute(anonKey, code, grant.getGrantKey(), grant.getAmount());
            if (executed.ok() || ALREADY_GRANTED.equals(executed.errorCode())) {
                confirm(grant, anonKey);
            } else {
                fail(grant, "execute", executed);
            }
        } catch (Exception e) {
            log.warn("프로모션 지급 중 오류 - grantId: {}", grantId, e);
            grant.retryLater("호출 오류: " + e.getMessage());
            repository.save(grant);
        }
    }

    private void confirm(PromotionGrant grant, String anonKey) {
        TossPromotionApi.Response result = api.result(anonKey, codeFor(grant), grant.getGrantKey());
        String status = result.ok() ? result.success().asText("") : "";
        switch (status) {
            case "SUCCESS" -> {
                grant.markGranted();
                log.info("프로모션 지급 완료 - grantId: {}, amount: {}", grant.getId(), grant.getAmount());
            }
            case "FAILED" -> {
                grant.saveGrantKey(null);
                grant.retryLater("토스 지급 실패(FAILED)");
            }
            default -> grant.markPending();
        }
        repository.save(grant);
    }

    private void fail(PromotionGrant grant, String step, TossPromotionApi.Response response) {
        String reason = step + " " + response.resultType() + " " + response.errorCode() + " " + response.reason();
        if (PERMANENT_ERRORS.contains(response.errorCode())) {
            log.error("프로모션 지급 불가 - grantId: {}, {}", grant.getId(), reason);
            grant.markFailed(reason);
        } else {
            log.warn("프로모션 지급 재시도 예정 - grantId: {}, {}", grant.getId(), reason);
            grant.retryLater(reason);
        }
        repository.save(grant);
    }

    public void sweep() {
        if (!anyConfigured()) return;
        LocalDateTime now = now();

        for (PromotionGrant g : repository.findTop50ByStatusAndUpdatedAtBeforeOrderByIdAsc(
                PromotionGrantStatus.SENDING, now.minus(SENDING_STUCK_AFTER))) {
            repository.claim(g.getId(), PromotionGrantStatus.SENDING, PromotionGrantStatus.RECORDED, now);
        }

        List<PromotionGrant> retry = repository.findTop50ByStatusAndUpdatedAtBeforeOrderByIdAsc(
                PromotionGrantStatus.RECORDED, now.minus(RETRY_AFTER));
        retry.stream().filter(this::payable).forEach(g -> grant(g.getId()));

        for (PromotionGrant g : repository.findTop50ByStatusAndUpdatedAtBeforeOrderByIdAsc(
                PromotionGrantStatus.PENDING, now.minus(POLL_AFTER))) {
            poll(g);
        }
    }

    private void poll(PromotionGrant grant) {
        String anonKey = anonKeyOf(grant);
        if (anonKey == null || grant.getGrantKey() == null) return;
        try {
            confirm(grant, anonKey);
        } catch (Exception e) {
            log.warn("프로모션 결과 조회 오류 - grantId: {}", grant.getId(), e);
        }
    }

    static String anonKeyOf(PromotionGrant grant) {
        String id = grant.getUser().getTossUserId();
        if (id == null || !id.startsWith(TOSS_USER_PREFIX) || id.length() == TOSS_USER_PREFIX.length()) return null;
        return id.substring(TOSS_USER_PREFIX.length());
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }
}
