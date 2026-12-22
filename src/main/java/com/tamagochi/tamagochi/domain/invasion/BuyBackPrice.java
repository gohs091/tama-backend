package com.tamagochi.tamagochi.domain.invasion;

import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;

public record BuyBackPrice(int red, int black) {

    public static BuyBackPrice of(EvolutionStage stage) {
        return switch (stage == null ? EvolutionStage.BABY : stage) {
            case ADULT -> new BuyBackPrice(8, 2000);
            case CHILD -> new BuyBackPrice(5, 1200);
            default -> new BuyBackPrice(2, 500);
        };
    }
}
