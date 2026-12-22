package com.tamagochi.tamagochi.domain.tamagotchi;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TamagotchiSulkTest {
    private static final VitalsRule RULE = new VitalsRule(6, 12, Duration.ofHours(4), 60, 8, Duration.ofDays(365));
    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 17, 12, 0);
    private static final LocalDate DAY = T0.toLocalDate();

    private static Tamagotchi left() {
        Tamagotchi pet = Tamagotchi.builder().name("나비").evolutionStage(EvolutionStage.CHILD).hunger(50).strength(50).build();
        pet.applyTime(T0.minusDays(3), RULE);
        pet.applyTime(T0.minusDays(3).plusHours(20), RULE);
        assertThat(pet.isDead()).isTrue();
        return pet;
    }

    @Test
    @DisplayName("하루에 한 번 달랠 수 있고, 사흘 달래면 다 달랜 것이다. 떠나지 않은 끄적이는 달랠 수 없다")
    void soothe() {
        Tamagotchi pet = left();
        assertThat(pet.soothes()).isZero();
        assertThat(pet.soothe(DAY)).isEqualTo(1);
        assertThat(pet.soothe(DAY)).isEqualTo(1);
        assertThat(pet.soothed()).isFalse();
        assertThat(pet.soothe(DAY.plusDays(1))).isEqualTo(2);
        assertThat(pet.soothe(DAY.plusDays(4))).isEqualTo(3);
        assertThat(pet.soothed()).isTrue();

        Tamagotchi home = Tamagotchi.builder().evolutionStage(EvolutionStage.BABY).hunger(50).strength(50).build();
        assertThatThrownBy(() -> home.soothe(DAY)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> home.comeBack(T0)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("돌아오면 떠나기 전 그대로(이름 · 단계)이고 배 · 파워가 반쯤 차 있으며, 돌아오자마자 또 떠나지 않는다")
    void comeBack() {
        Tamagotchi pet = left();
        pet.soothe(DAY);
        pet.comeBack(T0);

        assertThat(pet.isDead()).isFalse();
        assertThat(pet.getName()).isEqualTo("나비");
        assertThat(pet.getEvolutionStage()).isEqualTo(EvolutionStage.CHILD);
        assertThat(pet.getHunger()).isEqualTo(Tamagotchi.INITIAL_HUNGER);
        assertThat(pet.getStrength()).isEqualTo(Tamagotchi.INITIAL_STRENGTH);
        assertThat(pet.getPoopCount()).isZero();
        assertThat(pet.soothes()).isZero();

        pet.applyTime(T0.plusMinutes(1), RULE);
        pet.applyTime(T0.plusHours(1), RULE);
        assertThat(pet.isDead()).isFalse();
        assertThat(pet.getHunger()).isBetween(Tamagotchi.INITIAL_HUNGER, Tamagotchi.INITIAL_HUNGER + 12);
    }
}
