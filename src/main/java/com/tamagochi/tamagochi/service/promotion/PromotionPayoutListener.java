package com.tamagochi.tamagochi.service.promotion;

import com.tamagochi.tamagochi.domain.promotion.PromotionRecordedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
@ConditionalOnExpression("'${tamagotchi.promotion.mode:off}' == 'grant' or '${tamagotchi.promotion.evolution.mode:off}' == 'grant'")
public class PromotionPayoutListener {

    private final PromotionGranter granter;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRecorded(PromotionRecordedEvent event) {
        granter.grant(event.grantId());
    }
}
