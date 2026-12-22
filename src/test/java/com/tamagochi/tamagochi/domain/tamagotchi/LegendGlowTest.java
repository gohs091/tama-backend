package com.tamagochi.tamagochi.domain.tamagotchi;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LegendGlowTest {

    private Tamagotchi baby() {
        return Tamagotchi.builder().evolutionStage(EvolutionStage.BABY).hunger(50).strength(50).build();
    }

    @Test
    void 전설_잉크로_진화하면_반짝이가_켜지고_다음_진화에도_남는다() {
        Tamagotchi pet = baby();
        pet.setInkLoadout("phoenix", null, null);
        pet.evolve(EvolutionStage.CHILD);
        assertThat(pet.legendGlow()).isTrue();
        pet.evolve(EvolutionStage.ADULT);
        assertThat(pet.legendGlow()).isTrue();
    }

    @Test
    void 전설이_아닌_잉크나_잉크_없이는_켜지지_않는다() {
        Tamagotchi pet = baby();
        pet.setInkLoadout("lava", null, null);
        pet.evolve(EvolutionStage.CHILD);
        assertThat(pet.legendGlow()).isFalse();
        pet.evolve(EvolutionStage.ADULT);
        assertThat(pet.legendGlow()).isFalse();
    }
}
