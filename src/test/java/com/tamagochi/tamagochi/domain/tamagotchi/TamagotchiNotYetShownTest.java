package com.tamagochi.tamagochi.domain.tamagotchi;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TamagotchiNotYetShownTest {

    private static Tamagotchi.TamagotchiBuilder pet(EvolutionStage stage) {
        return Tamagotchi.builder().evolutionStage(stage).hunger(50).strength(50);
    }

    @Test
    @DisplayName("사람이 만든 끄적이는 낙서 단계에 못 나가고, 스케치 · 완성작으로 자라면 나간다")
    void drawnByPeople() {
        assertThat(pet(EvolutionStage.BABY).babyImageKey("public/pets/a/baby.png").build().notYetShown()).isTrue();
        assertThat(pet(EvolutionStage.BABY).ownDoodleId("own7").babyImageKey("public/pets/a/baby.png").build().notYetShown()).isTrue();
        assertThat(pet(EvolutionStage.CHILD).childImageKey("public/pets/a/child.png").build().notYetShown()).isFalse();
        assertThat(pet(EvolutionStage.ADULT).ownDoodleId("own7").adultImageKey("public/pets/a/adult.png").build().notYetShown()).isFalse();
    }

    @Test
    @DisplayName("마을 끄적이(스타팅)는 낙서 단계에도 나가고, 알은 알 모양으로 구경만 하니 막지 않는다")
    void startersAndEggs() {
        assertThat(pet(EvolutionStage.BABY).starterId("rabbit").build().notYetShown()).isFalse();
        assertThat(pet(EvolutionStage.EGG).build().notYetShown()).isFalse();
        assertThat(pet(EvolutionStage.EGG).ownDoodleId("own7").build().notYetShown()).isFalse();
    }

    @Test
    @DisplayName("자랐는데 자란 그림이 아직 없는 나만의 끄적이는 못 나간다 (그 사이에 낙서 그림이 대신 나가지 않게)")
    void grownButNotPainted() {
        assertThat(pet(EvolutionStage.CHILD).ownDoodleId("own7").build().notYetShown()).isTrue();
        assertThat(pet(EvolutionStage.CHILD).ownDoodleId("own7").childImageKey(" ").build().notYetShown()).isTrue();
        assertThat(pet(EvolutionStage.CHILD).build().notYetShown()).isFalse();
    }
}
