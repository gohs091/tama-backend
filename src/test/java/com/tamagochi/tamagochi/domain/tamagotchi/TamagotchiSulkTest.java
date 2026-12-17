package com.tamagochi.tamagochi.domain.tamagotchi;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 떠난 끄적이는 삐져서 마을에 있다: 달래면 돌아온다 (2026-12-17) */
class TamagotchiSulkTest {

    // 포만감 6분/1, 파워 12분/1, 0인 채 4시간이면 떠남, 응가 60분/1, 8개면 떠남
    private static final VitalsRule RULE = new VitalsRule(6, 12, Duration.ofHours(4), 60, 8, Duration.ofDays(365));
    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 17, 12, 0);
    private static final LocalDate DAY = T0.toLocalDate();

    /** 굶고 응가가 쌓여 떠난 스케치 단계 끄적이 */
    private static Tamagotchi left() {
        Tamagotchi pet = Tamagotchi.builder().name("나비").evolutionStage(EvolutionStage.CHILD).hunger(50).strength(50).build();
        pet.applyTime(T0.minusDays(3), RULE);
        pet.applyTime(T0.minusDays(3).plusHours(20), RULE);   // 굶은 채 네 시간을 넘겼다
        assertThat(pet.isDead()).isTrue();
        return pet;
    }

    @Test
    @DisplayName("하루에 한 번 달랠 수 있고, 사흘 달래면 다 달랜 것이다. 떠나지 않은 끄적이는 달랠 수 없다")
    void soothe() {
        Tamagotchi pet = left();
        assertThat(pet.soothes()).isZero();
        assertThat(pet.soothe(DAY)).isEqualTo(1);
        assertThat(pet.soothe(DAY)).isEqualTo(1);   // 같은 날 또 달래도 그대로
        assertThat(pet.soothed()).isFalse();
        assertThat(pet.soothe(DAY.plusDays(1))).isEqualTo(2);
        assertThat(pet.soothe(DAY.plusDays(4))).isEqualTo(3);   // 날을 걸러도 이어진다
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
        assertThat(pet.soothes()).isZero();   // 다음에 또 삐지면 처음부터 달랜다

        // 한 시간이 흘러도 떠나지 않는다 (떠난 때의 굶은 시각 · 응가가 남아 있지 않다)
        pet.applyTime(T0.plusMinutes(1), RULE);
        pet.applyTime(T0.plusHours(1), RULE);
        assertThat(pet.isDead()).isFalse();
        assertThat(pet.getHunger()).isBetween(Tamagotchi.INITIAL_HUNGER, Tamagotchi.INITIAL_HUNGER + 12);
    }
}
