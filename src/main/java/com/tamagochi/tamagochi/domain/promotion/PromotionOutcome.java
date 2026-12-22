package com.tamagochi.tamagochi.domain.promotion;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class PromotionOutcome {

    public enum Result {
        RECORDED,
        BELOW_TIER,
        DAILY_LIMIT
    }

    private Result result;
    private int tier;
    private int amount;
    private int remainingToday;
}
