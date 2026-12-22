package com.tamagochi.tamagochi.domain.promotion;

public final class PromotionRules {
    public static final int MAX_COUNTED_TAPS = 50;
    public static final int TIER1_MIN_TAPS = 30;
    public static final int TIER2_MIN_TAPS = 40;
    public static final int TIER1_AMOUNT = 1;
    public static final int TIER2_AMOUNT = 2;
    public static final int DAILY_LIMIT = 3;

    private PromotionRules() {
    }

    public record Tier(int minTaps, int amount) {
    }

    public static java.util.List<Tier> tiers() {
        return java.util.List.of(new Tier(TIER1_MIN_TAPS, TIER1_AMOUNT), new Tier(TIER2_MIN_TAPS, TIER2_AMOUNT));
    }

    public static int tierForTaps(int taps) {
        int counted = Math.min(Math.max(taps, 0), MAX_COUNTED_TAPS);
        if (counted >= TIER2_MIN_TAPS) return 2;
        if (counted >= TIER1_MIN_TAPS) return 1;
        return 0;
    }

    public static int amountForTier(int tier) {
        return switch (tier) {
            case 1 -> TIER1_AMOUNT;
            case 2 -> TIER2_AMOUNT;
            default -> 0;
        };
    }
}
