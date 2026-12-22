package com.tamagochi.tamagochi.domain.promotion;

import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder
public class PromotionInfo {
    private boolean enabled;
    private int dailyLimit;
    private int remainingToday;
    private int maxCountedTaps;
    private List<PromotionRules.Tier> tiers;
}
