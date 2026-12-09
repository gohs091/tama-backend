package com.tamagochi.tamagochi.domain.tamagotchi;

import com.tamagochi.tamagochi.controller.dto.TamagotchiResponse;
import com.tamagochi.tamagochi.domain.battle.BattleSkill;
import com.tamagochi.tamagochi.service.battle.BattleSkillService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StarterPetTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 3, 12, 0);

    private Tamagotchi egg() {
        return Tamagotchi.builder().evolutionStage(EvolutionStage.EGG).hunger(50).strength(50).eggSince(NOW).build();
    }

    @Test
    @DisplayName("목록의 기술은 앱이 그릴 수 있는 값이다: 다듬어도 그대로이고, 아이마다 세 단계에 하나씩 있다")
    void catalog_skillsAreValid() {
        assertThat(StarterCatalog.all()).extracting(StarterCatalog.Starter::id).containsExactly("cat", "dog", "rabbit", "tiger", "train", "dino", "crow");   // 앱의 STARTER_INFO 와 같은 아이들
        for (StarterCatalog.Starter s : StarterCatalog.all()) {
            assertThat(s.kind()).isNotBlank();
            assertThat(s.skills()).hasSize(3);
            for (BattleSkill k : s.skills()) {
                assertThat(BattleSkill.sanitize(k.template(), k.name(), k.colors(), k.particle())).as(s.id() + " " + k.name()).isEqualTo(k);
            }
        }
        assertThat(StarterCatalog.has("dragon")).isFalse();
        assertThat(StarterCatalog.has(null)).isFalse();
        assertThat(StarterCatalog.skill("rabbit", EvolutionStage.EGG)).isEmpty();
        assertThat(StarterCatalog.skill(null, EvolutionStage.BABY)).isEmpty();
    }

    @Test
    @DisplayName("알일 때만 스타팅으로 정할 수 있다. 모르는 아이 · 깨어난 뒤는 거절한다. 같은 알에서 다른 아이로 바꾸는 것은 된다")
    void adopt_onlyAsEgg() {
        Tamagotchi pet = egg();
        assertThat(pet.isStarter()).isFalse();
        assertThatThrownBy(() -> pet.adoptStarter("dragon")).isInstanceOf(IllegalArgumentException.class);
        pet.adoptStarter("rabbit");
        pet.adoptStarter("tiger");
        assertThat(pet.getStarterId()).isEqualTo("tiger");
        pet.hatch();
        assertThatThrownBy(() -> pet.adoptStarter("rabbit")).isInstanceOf(IllegalStateException.class);
        assertThat(pet.getStarterId()).isEqualTo("tiger");
    }

    @Test
    @DisplayName("스타팅의 알은 두 번째부터도 붉은 잉크 없이 깨운다. 새 알이 되면 스타팅 표시는 지워지고 예전 규칙으로 돌아간다")
    void hatch_isAlwaysFree_andResetClears() {
        Tamagotchi pet = egg();
        pet.adoptStarter("rabbit");
        pet.hatch();
        pet.reset(NOW);                       // 잡혀가서 다시 시작
        assertThat(pet.isStarter()).isFalse();
        assertThat(pet.hatchFree(NOW)).isFalse();   // 그리는 끄적이라면 두 번째 알은 붉은 잉크가 든다
        pet.adoptStarter("rabbit");                 // 같은 스타팅으로 다시
        assertThat(pet.hatchFree(NOW)).isTrue();
        assertThat(pet.freeHatchAt()).isNull();     // 기다릴 것이 없다
        assertThat(TamagotchiResponse.from(pet, NOW).getHatchFreeBy()).isEqualTo("STARTER");
        assertThat(TamagotchiResponse.from(pet, NOW).isHatchFree()).isTrue();
    }

    @Test
    @DisplayName("기술: 스타팅은 단계마다 미리 정한 기술을 바로 준다 (저장하지 않는다). 진화하면 그 단계의 기술로 바뀐다")
    void skill_followsStage() {
        Tamagotchi pet = egg();
        pet.adoptStarter("tiger");
        assertThat(BattleSkillService.current(pet)).isEmpty();          // 알은 기술이 없다
        pet.hatch();
        assertThat(BattleSkillService.current(pet)).contains(StarterCatalog.find("tiger").orElseThrow().skills().get(0));
        assertThat(pet.getSkillTemplate()).isNull();
        TamagotchiResponse res = TamagotchiResponse.from(pet, NOW);
        assertThat(res.getStarterId()).isEqualTo("tiger");
        assertThat(res.getSkill().name()).isEqualTo("아기 발톱");
        assertThat(res.getSketchImageUrl()).isNull();                   // 원본 그림이 없다: 앱은 starterId 로 그림을 채운다
    }

    @Test
    @DisplayName("그려서 키우는 끄적이는 그대로다: 스타팅 표시가 없고, 저장된 기술이 없으면 빈 값")
    void drawnPet_unchanged() {
        Tamagotchi pet = egg();
        pet.hatch();
        assertThat(pet.isStarter()).isFalse();
        assertThat(BattleSkillService.current(pet)).isEmpty();
        assertThat(TamagotchiResponse.from(pet, NOW).getStarterId()).isNull();
    }
}
