package com.tamagochi.tamagochi.domain.tamagotchi;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class DigestAndSickTest {
    private static final VitalsRule RULE = new VitalsRule(8, 16, Duration.ofHours(6), 60, 13, Duration.ofMinutes(5));
    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 4, 10, 0);

    private static Tamagotchi pet(EvolutionStage stage, int satiety, int strength, String starterId) {
        return Tamagotchi.builder().name("끄적이").evolutionStage(stage).hunger(100 - satiety).strength(strength).starterId(starterId).build();
    }

    private static LocalDateTime run(Tamagotchi p, LocalDateTime from, int minutes) {
        for (int m = 0; m <= minutes; m++) p.applyTime(from.plusMinutes(m), RULE);
        return from.plusMinutes(minutes);
    }

    @Test
    @DisplayName("소화: 포만감이 줄어든 만큼 쌓인다. 배가 비면 멈추고, 다시 먹이면 이어서 쌓인다. 몰아 먹여도 빨라지지 않는다")
    void digest() {
        Tamagotchi p = pet(EvolutionStage.BABY, 10, 100, "rabbit");
        assertThat(p.digested()).isZero();
        LocalDateTime t = run(p, T0, 80);
        assertThat(p.digested()).isEqualTo(10);
        assertThat(p.satiety()).isZero();
        t = run(p, t, 120);
        assertThat(p.digested()).isEqualTo(10);
        p.refill(50);
        int fed = p.satiety();
        t = run(p, t, 80);
        assertThat(p.digested()).isEqualTo(20);
        assertThat(p.satiety()).isEqualTo(fed - 10);
    }

    @Test
    @DisplayName("자는 동안에는 배가 꺼지지 않으니 소화도 쌓이지 않는다. 알은 아무것도 쌓이지 않는다")
    void noDigestWhileFrozen() {
        Tamagotchi egg = pet(EvolutionStage.EGG, 100, 100, "rabbit");
        run(egg, T0, 160);
        assertThat(egg.digested()).isZero();
        Tamagotchi asleep = Tamagotchi.builder().name("끄적이").evolutionStage(EvolutionStage.BABY).hunger(0).strength(100).starterId("rabbit").sleeping(true).build();
        run(asleep, T0, 160);
        assertThat(asleep.digested()).isZero();
    }

    @Test
    @DisplayName("완성작: 스타팅은 여신의 가호를 받지 않아 배가 꺼지고 소화가 쌓인다. 그려서 키운 끄적이는 지금처럼 가호를 받는다")
    void adultStarterDigests() {
        Tamagotchi starter = pet(EvolutionStage.ADULT, 100, 100, "tiger"), drawn = pet(EvolutionStage.ADULT, 100, 100, null);
        assertThat(starter.hasGoddessBlessing()).isFalse();
        assertThat(drawn.hasGoddessBlessing()).isTrue();
        run(starter, T0, 160);
        run(drawn, T0, 160);
        assertThat(starter.digested()).isEqualTo(20);
        assertThat(starter.satiety()).isEqualTo(80);
        assertThat(drawn.digested()).isZero();
        assertThat(drawn.satiety()).isEqualTo(100);
    }

    @Test
    @DisplayName("병: 파워가 20 아래로 내려가면 걸린다 → 40 이상으로 올리면 낫기 시작한다 → 그때부터 60분이 지나야 낫는다")
    void sickAndMend() {
        Tamagotchi p = pet(EvolutionStage.BABY, 100, 21, "rabbit");
        assertThat(p.sick(T0)).isEqualTo(SickRules.Sick.NONE);
        LocalDateTime t = run(p, T0, 40);
        assertThat(p.getStrength()).isEqualTo(19);
        assertThat(p.sick(t).state()).isEqualTo(SickRules.State.SICK);
        assertThat(p.sick(t).ill()).isTrue();

        p.addStrength(10);
        t = run(p, t, 5);
        assertThat(p.sick(t).state()).isEqualTo(SickRules.State.SICK);

        p.addStrength(15);
        assertThat(p.sick(t)).isEqualTo(new SickRules.Sick(SickRules.State.MEND, 3600));
        t = run(p, t, 1);
        LocalDateTime started = t.minusMinutes(1);
        t = run(p, t, 58);
        assertThat(p.sick(t).state()).isEqualTo(SickRules.State.MEND);
        assertThat(p.sick(t).mendLeftSeconds()).isEqualTo(Duration.between(t, started.plusMinutes(60)).toSeconds());
        t = run(p, t, 2);
        assertThat(p.sick(t)).isEqualTo(SickRules.Sick.NONE);
        assertThat(p.getSickSince()).isNull();
        assertThat(p.getMendSince()).isNull();
    }

    @Test
    @DisplayName("낫는 동안 파워가 다시 20 아래로 내려가면 처음부터다. 새 알이 되면 병도 소화한 양도 사라진다")
    void relapseAndReset() {
        Tamagotchi p = pet(EvolutionStage.BABY, 100, 10, "rabbit");
        LocalDateTime t = run(p, T0, 1);
        p.addStrength(35);
        t = run(p, t, 30);
        assertThat(p.sick(t).state()).isEqualTo(SickRules.State.MEND);
        p.devCondition(null, 15, t);
        assertThat(p.sick(t).state()).isEqualTo(SickRules.State.SICK);
        assertThat(p.getMendSince()).isNull();
        p.addStrength(40);
        t = run(p, t, 59);
        assertThat(p.sick(t).state()).isEqualTo(SickRules.State.MEND);

        p.devCondition(50, null, t);
        p.reset(t);
        assertThat(p.digested()).isZero();
        assertThat(p.sick(t)).isEqualTo(SickRules.Sick.NONE);
    }
}
