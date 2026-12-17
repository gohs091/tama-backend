package com.tamagochi.tamagochi.domain.invasion;

import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BuyBackPriceTest {

    @Test
    @DisplayName("되사 오는 값: 단계가 높을수록, 레벨 다섯마다 비싸진다")
    void price() {
        assertThat(BuyBackPrice.of(EvolutionStage.BABY, 1)).isEqualTo(new BuyBackPrice(5, 1500));
        assertThat(BuyBackPrice.of(EvolutionStage.BABY, 4)).isEqualTo(new BuyBackPrice(5, 1500));
        assertThat(BuyBackPrice.of(EvolutionStage.BABY, 5)).isEqualTo(new BuyBackPrice(6, 1800));
        assertThat(BuyBackPrice.of(EvolutionStage.CHILD, 12)).isEqualTo(new BuyBackPrice(10, 3100));
        assertThat(BuyBackPrice.of(EvolutionStage.ADULT, 30)).isEqualTo(new BuyBackPrice(18, 5800));
        assertThat(BuyBackPrice.of(null, 0)).isEqualTo(new BuyBackPrice(5, 1500));
    }
}
