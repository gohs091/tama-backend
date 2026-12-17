package com.tamagochi.tamagochi.domain.invasion;

import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionRules;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BuyBackPriceTest {

    @Test
    @DisplayName("되사 오는 값: 잡혀갈 때의 단계로 정해진다 (레벨은 넣지 않는다)")
    void price() {
        assertThat(BuyBackPrice.of(EvolutionStage.BABY)).isEqualTo(new BuyBackPrice(5, 1500));
        assertThat(BuyBackPrice.of(EvolutionStage.CHILD)).isEqualTo(new BuyBackPrice(8, 2500));
        assertThat(BuyBackPrice.of(EvolutionStage.ADULT)).isEqualTo(new BuyBackPrice(12, 4000));
        assertThat(BuyBackPrice.of(null)).isEqualTo(new BuyBackPrice(5, 1500));
    }

    @Test
    @DisplayName("되사 온 아이는 닿았던 단계까지 진화 값이 싸다: 그 위 단계와 다른 끄적이는 제값")
    void cheapEvolve() {
        int child = EvolutionRules.evolveInk(EvolutionStage.CHILD), adult = EvolutionRules.evolveInk(EvolutionStage.ADULT);
        Tamagotchi plain = Tamagotchi.builder().evolutionStage(EvolutionStage.EGG).hunger(50).strength(50).build();
        assertThat(plain.evolveInk(EvolutionStage.CHILD)).isEqualTo(child);
        assertThat(plain.evolveInk(EvolutionStage.ADULT)).isEqualTo(adult);

        Tamagotchi wasChild = Tamagotchi.builder().evolutionStage(EvolutionStage.EGG).hunger(50).strength(50).build();
        wasChild.cheapEvolveUpTo(EvolutionStage.CHILD);
        assertThat(wasChild.evolveInk(EvolutionStage.CHILD)).isEqualTo(child * Tamagotchi.CHEAP_EVOLVE_PERCENT / 100);
        assertThat(wasChild.evolveInk(EvolutionStage.ADULT)).isEqualTo(adult);   // 닿지 못했던 단계는 제값

        Tamagotchi wasAdult = Tamagotchi.builder().evolutionStage(EvolutionStage.EGG).hunger(50).strength(50).build();
        wasAdult.cheapEvolveUpTo(EvolutionStage.ADULT);
        assertThat(wasAdult.evolveInk(EvolutionStage.CHILD)).isEqualTo(child * Tamagotchi.CHEAP_EVOLVE_PERCENT / 100);
        assertThat(wasAdult.evolveInk(EvolutionStage.ADULT)).isEqualTo(adult * Tamagotchi.CHEAP_EVOLVE_PERCENT / 100);

        Tamagotchi wasBaby = Tamagotchi.builder().evolutionStage(EvolutionStage.EGG).hunger(50).strength(50).build();
        wasBaby.cheapEvolveUpTo(EvolutionStage.BABY);   // 낙서에서 잡혀갔으면 아낄 진화 값이 없다
        assertThat(wasBaby.evolveInk(EvolutionStage.CHILD)).isEqualTo(child);

        wasAdult.reset();   // 새로 시작하면 할인도 끝난다
        assertThat(wasAdult.evolveInk(EvolutionStage.CHILD)).isEqualTo(child);
    }
}
