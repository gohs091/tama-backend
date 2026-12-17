package com.tamagochi.tamagochi.domain.invasion;

import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;

/**
 * 잡혀간 끄적이를 영업부에서 되사 오는 값 (2026-12-17 주인: "붉은 잉크랑 검은 잉크로만 사 올 수 있게"). 둘 가운데 하나로 낸다.
 * 되사 온 아이는 낙서부터 다시 키운다. 값으로 얻는 것은 그 아이(그림) 와, 잡혀갈 때 닿았던 단계까지의 진화 값 할인이다
 * ("되사 오기는 그냥 진화 비용을 아끼는 용도인 거고, 무조건 낙서부터로 시작해야 돼" · "낙서도 있지 … 낙서 그리는 것도 비싼데").
 * 낙서 붉은 5 · 검은 1,500 / 스케치 8 · 2,500 / 완성작 12 · 4,000. 레벨은 값에 넣지 않는다 (어차피 처음부터 다시 키운다).
 */
public record BuyBackPrice(int red, int black) {

    public static BuyBackPrice of(EvolutionStage stage) {
        return switch (stage == null ? EvolutionStage.BABY : stage) {
            case ADULT -> new BuyBackPrice(12, 4000);
            case CHILD -> new BuyBackPrice(8, 2500);
            default -> new BuyBackPrice(5, 1500);
        };
    }
}
