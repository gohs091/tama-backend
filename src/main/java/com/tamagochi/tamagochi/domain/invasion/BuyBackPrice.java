package com.tamagochi.tamagochi.domain.invasion;

import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;

/**
 * 잡혀간 끄적이를 영업부에서 되사 오는 값 (2026-12-17 주인: "레벨이 높고 진화 단계가 높을수록 다시 사 오는 비용이 비싸" ·
 * "붉은 잉크랑 검은 잉크로만 사 올 수 있게"). 둘 가운데 하나로 낸다.
 * 단계 값: 낙서 붉은 5 · 검은 1,500 / 스케치 8 · 2,500 / 완성작 12 · 4,000. 레벨 다섯마다 붉은 +1 · 검은 +300.
 * (값은 주인이 승인한 임시값이다. 하루에 버는 검은 잉크를 보고 다시 맞춘다)
 */
public record BuyBackPrice(int red, int black) {

    static final int LEVEL_STEP = 5, RED_PER_STEP = 1, BLACK_PER_STEP = 300;

    public static BuyBackPrice of(EvolutionStage stage, int level) {
        int steps = Math.max(0, level) / LEVEL_STEP;
        int red, black;
        switch (stage == null ? EvolutionStage.BABY : stage) {
            case ADULT -> { red = 12; black = 4000; }
            case CHILD -> { red = 8; black = 2500; }
            default -> { red = 5; black = 1500; }
        }
        return new BuyBackPrice(red + steps * RED_PER_STEP, black + steps * BLACK_PER_STEP);
    }
}
