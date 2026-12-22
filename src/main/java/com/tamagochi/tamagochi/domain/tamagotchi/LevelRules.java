package com.tamagochi.tamagochi.domain.tamagotchi;

public final class LevelRules {

    public static final int START_LEVEL = 1;
    public static final int EXP_PER_STAR = 5;
    public static final int ZONE_EXP_DIVISOR = 2;
    public static final int ZONE_EXP_PER_LEVEL = 60;

    public static final int START_WEIGHT_DG = 100;
    public static final int OVERFEED_AT = 80;
    public static final int FEED_WEIGHT_DG = 1;
    public static final int TRAINING_WEIGHT_DG = 1;
    public static final int MIN_WEIGHT_DG = 50;

    public static final int MIGHT_PER_LEVEL = 5;
    public static final int MIGHT_PER_TRAINING = 1;

    private LevelRules() {
    }

    public static int expToNext(int level) {
        return 20 + 10 * level;
    }

    public static int zoneSpan(EvolutionStage stage) {
        return switch (stage) {
            case BABY -> 5;
            case CHILD -> 19;
            case EGG, ADULT -> 0;
        };
    }

    public static int zoneStart(EvolutionStage stage) {
        return switch (stage) {
            case BABY -> 6;
            case CHILD -> 26;
            case EGG, ADULT -> 0;
        };
    }

    public static int zoneEnd(EvolutionStage stage) {
        return switch (stage) {
            case BABY -> 10;
            case CHILD -> 30;
            case EGG, ADULT -> 0;
        };
    }

    public static int expForTaps(int taps, boolean inZone) {
        int exp = EvolutionRules.gainForTaps(taps) * EXP_PER_STAR;
        return inZone ? (exp + ZONE_EXP_DIVISOR - 1) / ZONE_EXP_DIVISOR : exp;
    }

    public static int mightForLevel(int level) {
        return Math.max(0, level - START_LEVEL) * MIGHT_PER_LEVEL;
    }
}
