package com.tamagochi.tamagochi.service.promotion;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnExpression("'${tamagotchi.promotion.mode:off}' == 'grant' or '${tamagotchi.promotion.evolution.mode:off}' == 'grant'")
public class PromotionPayoutScheduler {

    private final PromotionGranter granter;

    @Scheduled(fixedDelay = 30_000, initialDelay = 30_000)
    public void sweep() {
        try {
            granter.sweep();
        } catch (Exception e) {
            log.error("프로모션 지급 점검 중 오류", e);
        }
    }
}
