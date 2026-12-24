package com.tamagochi.tamagochi.domain.tamagotchi;

public final class EvolutionRules {

    private EvolutionRules() {
    }

    public static int gaugeMax(EvolutionStage stage) {
        return switch (stage) {
            case BABY -> 10;
            case CHILD -> 60;
            case EGG, ADULT -> 0;
        };
    }

    public static int gainForTaps(int taps) {
        if (taps >= 33) return 3;
        if (taps >= 15) return 2;
        return 1;
    }

    private static volatile int childInk = 1500;
    private static volatile int adultInk = 2000;

    public static void setEvolveInk(int child, int adult) {
        if (child < 0 || adult < 0) throw new IllegalArgumentException("진화 잉크 값이 올바르지 않습니다.");
        childInk = child;
        adultInk = adult;
    }

    public static int evolveInk(EvolutionStage next) {
        if (next == null) return 0;
        return switch (next) {
            case CHILD -> childInk;
            case ADULT -> adultInk;
            case EGG, BABY -> 0;
        };
    }

    public static EvolutionStage next(EvolutionStage stage) {
        return switch (stage) {
            case EGG -> EvolutionStage.BABY;
            case BABY -> EvolutionStage.CHILD;
            case CHILD -> EvolutionStage.ADULT;
            case ADULT -> null;
        };
    }
}
