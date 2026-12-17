package com.tamagochi.tamagochi.domain.invasion;

import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;

/**
 * 잡혀간 끄적이를 영업부에서 되사 오는 값 (2026-12-17 주인: "붉은 잉크랑 검은 잉크로만 사 올 수 있게"). 둘 가운데 하나로 낸다.
 * 되사 온 아이는 낙서부터 다시 키운다. 값으로 얻는 것은 그 아이(그림) 와, 잡혀갈 때 닿았던 단계까지의 진화 값 할인이다
 * ("되사 오기는 그냥 진화 비용을 아끼는 용도인 거고, 무조건 낙서부터로 시작해야 돼" · "낙서도 있지 … 낙서 그리는 것도 비싼데").
 * 낙서 붉은 2 · 검은 500 / 스케치 5 · 1,200 / 완성작 8 · 2,000. 레벨은 값에 넣지 않는다 (어차피 처음부터 다시 키운다).
 * 값을 내린 까닭 (2026-12-17 주인: "너무 비싸긴 하네 내려"): 새 아이를 만드는 값이 광고 한 번(검은 잉크 200어치)인데 처음 값(1,500 · 2,500 · 4,000)은 광고 8 · 13 · 20번어치였다.
 * 지금 값은 되사 온 뒤 다시 키우는 데 드는 잉크(값 + 싼 진화 값)가 새 아이를 만들어 제값에 키우는 것보다 조금 싸게 잡았다: 스케치 1,200+300 대 200+1,500, 완성작 2,000+700 대 200+3,500. 낙서는 500 대 200 (정든 아이 값).
 */
public record BuyBackPrice(int red, int black) {

    public static BuyBackPrice of(EvolutionStage stage) {
        return switch (stage == null ? EvolutionStage.BABY : stage) {
            case ADULT -> new BuyBackPrice(8, 2000);
            case CHILD -> new BuyBackPrice(5, 1200);
            default -> new BuyBackPrice(2, 500);
        };
    }
}
