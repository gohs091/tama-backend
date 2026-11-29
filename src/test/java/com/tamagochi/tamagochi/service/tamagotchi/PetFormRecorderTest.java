package com.tamagochi.tamagochi.service.tamagotchi;

import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.LevelRules;
import com.tamagochi.tamagochi.domain.tamagotchi.PetForm;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.repository.tamagotchi.PetFormRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 모습 기록은 진화 직전 값을 그대로 남기고, 무슨 일이 있어도 예외를 밖으로 던지지 않는다 */
class PetFormRecorderTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private final Clock clock = Clock.fixed(Instant.parse("2026-11-30T03:00:00Z"), KST);   // 한국 시간 12:00
    private final PetFormRepository repository = mock(PetFormRepository.class);
    /** 넣자마자 그 자리에서 실행하는 실행기, 늘 같은 난수 */
    private final PetFormRecorder recorder = new PetFormRecorder(repository, clock, Runnable::run, () -> 0.25);

    /** 진화 가능 구간에 들어선 낙서. 잉크 칸 셋이 모두 차 있다 */
    private static Tamagotchi babyInZoneWithInks() {
        int level = LevelRules.zoneStart(EvolutionStage.BABY) + 1;
        return Tamagotchi.builder().evolutionStage(EvolutionStage.BABY).hunger(30).strength(55).poopCount(2).feedCount(7)
                .level(level).exp(12).stageStartLevel(LevelRules.START_LEVEL).pendingExp(0)
                .weightDg(104).might(33).sparWins(4).sparLosses(3).faction("ns")
                .inkMain("white-tiger").inkFamily1("family.beast").inkFamily2("rabbit").build();
    }

    private PetForm saved() {
        ArgumentCaptor<PetForm> captor = ArgumentCaptor.forClass(PetForm.class);
        verify(repository).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("직접 진화: 잉크 칸 셋, 쓰인 잉크의 등급 · 구역, 진화 직전 스탯이 남는다 (진화가 칸을 비운 뒤에도)")
    void manualEvolve_recordsInksAndStatsBeforeEvolution() {
        Tamagotchi pet = babyInZoneWithInks();
        int level = pet.level();

        pet.evolveIfReady();
        assertThat(pet.getInkMain()).isNull();   // 진화는 그대로 칸을 비운다
        recorder.record(1L, pet);

        PetForm f = saved();
        assertThat(f.getUserId()).isEqualTo(1L);
        assertThat(f.getPetPublicId()).isEqualTo(pet.getPublicId());
        assertThat(f.getStage()).isEqualTo("CHILD");
        assertThat(f.getFromStage()).isEqualTo("BABY");
        assertThat(f.getHow()).isEqualTo("MANUAL");
        assertThat(f.getInkMain()).isEqualTo("white-tiger");
        assertThat(f.getInkFamily1()).isEqualTo("family.beast");
        assertThat(f.getInkFamily2()).isEqualTo("rabbit");
        assertThat(f.getInkUsed()).isEqualTo("white-tiger");
        assertThat(f.getInkGrade()).isEqualTo("LEGEND");
        assertThat(f.getInkRegion()).isEqualTo("nature-spirits");
        assertThat(f.getInkSource()).isEqualTo(PetForm.SOURCE_RECORDED);
        assertThat(f.getLevel()).isEqualTo(level);
        assertThat(f.getExp()).isEqualTo(12);
        assertThat(f.getStageStartLevel()).isEqualTo(LevelRules.START_LEVEL);
        assertThat(f.getZoneStart()).isEqualTo(LevelRules.zoneStart(EvolutionStage.BABY));
        assertThat(f.getZoneEnd()).isEqualTo(LevelRules.zoneEnd(EvolutionStage.BABY));
        assertThat(f.isInZone()).isTrue();
        assertThat(f.getMight()).isEqualTo(33);
        assertThat(f.getWeightDg()).isEqualTo(104);
        assertThat(f.getStrength()).isEqualTo(55);
        assertThat(f.getSatiety()).isEqualTo(70);
        assertThat(f.getPoopCount()).isEqualTo(2);
        assertThat(f.getFeedCount()).isEqualTo(7);
        assertThat(f.getFaction()).isEqualTo("ns");
        assertThat(f.isLegendGlowBefore()).isFalse();
        assertThat(pet.legendGlow()).isTrue();    // 금테는 원래대로 켜진다
        assertThat(f.getChampionTier()).isZero();
        assertThat(f.getSparWins()).isEqualTo(4);
        assertThat(f.getSparLosses()).isEqualTo(3);
        assertThat(f.getEffectRoll()).isEqualTo(0.25);
        assertThat(f.getEffectPick()).isEqualTo(0.25);
        assertThat(f.getCreatedAt()).isEqualTo(LocalDateTime.of(2026, 11, 30, 12, 0));
    }

    @Test
    @DisplayName("예전 앱처럼 계열 칸에만 넣었으면 그 잉크가 쓰인 잉크이고, 계열 잉크라 구역은 없다")
    void familyOnly_inkUsedIsFirstFamily() {
        Tamagotchi pet = babyInZoneWithInks();
        pet.setInkLoadout(null, "family.beast", null);

        pet.evolveIfReady();
        recorder.record(1L, pet);

        PetForm f = saved();
        assertThat(f.getInkMain()).isNull();
        assertThat(f.getInkUsed()).isEqualTo("family.beast");
        assertThat(f.getInkGrade()).isEqualTo("FAMILY");
        assertThat(f.getInkRegion()).isNull();
    }

    @Test
    @DisplayName("부화: 잉크 없는 낙서 줄 (HATCH)")
    void hatch_recordsWithoutInk() {
        Tamagotchi pet = Tamagotchi.builder().evolutionStage(EvolutionStage.EGG).hunger(50).strength(50).build();

        pet.hatch();
        recorder.record(1L, pet);

        PetForm f = saved();
        assertThat(f.getStage()).isEqualTo("BABY");
        assertThat(f.getFromStage()).isEqualTo("EGG");
        assertThat(f.getHow()).isEqualTo("HATCH");
        assertThat(f.getInkMain()).isNull();
        assertThat(f.getInkFamily1()).isNull();
        assertThat(f.getInkFamily2()).isNull();
        assertThat(f.getInkUsed()).isNull();
        assertThat(f.getInkGrade()).isNull();
    }

    @Test
    @DisplayName("구간 끝을 넘겨 저절로 진화하면 AUTO")
    void overdue_isAuto() {
        int end = LevelRules.zoneEnd(EvolutionStage.BABY);
        Tamagotchi pet = Tamagotchi.builder().evolutionStage(EvolutionStage.BABY).hunger(50).strength(50)
                .level(end).exp(0).stageStartLevel(LevelRules.START_LEVEL).pendingExp(0)
                .weightDg(LevelRules.START_WEIGHT_DG).might(0).inkMain("rabbit").build();

        pet.addExp(LevelRules.ZONE_EXP_PER_LEVEL);
        recorder.record(1L, pet);

        PetForm f = saved();
        assertThat(f.getHow()).isEqualTo("AUTO");
        assertThat(f.getLevel()).isEqualTo(end + 1);
        assertThat(f.getInkUsed()).isEqualTo("rabbit");
        assertThat(f.getInkGrade()).isEqualTo("COMMON");
    }

    @Test
    @DisplayName("진화하지 않았으면 아무것도 남기지 않고, 한 번 남긴 진화는 다시 남기지 않는다")
    void noEvolution_recordsNothing() {
        Tamagotchi pet = babyInZoneWithInks();
        recorder.record(1L, pet);
        verifyNoInteractions(repository);

        pet.evolveIfReady();
        recorder.record(1L, pet);
        recorder.record(1L, pet);   // 같은 요청에서 또 불러도 꺼낸 것은 다시 없다
        verify(repository, times(1)).saveAndFlush(any());
    }

    @Test
    @DisplayName("같은 끄적이의 같은 모습이 이미 있으면 넘어간다")
    void existing_isSkipped() {
        when(repository.existsByPetPublicIdAndStage(anyString(), anyString())).thenReturn(true);
        Tamagotchi pet = babyInZoneWithInks();
        pet.evolveIfReady();

        recorder.record(1L, pet);

        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("유니크 제약에 걸려도, 저장소가 무슨 예외를 던져도, 실행기가 받지 않아도 밖으로 던지지 않는다")
    void failures_neverThrow() {
        Tamagotchi a = babyInZoneWithInks();
        a.evolveIfReady();
        when(repository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("uk_pet_form_pet_stage"));
        assertThatCode(() -> recorder.record(1L, a)).doesNotThrowAnyException();

        Tamagotchi b = babyInZoneWithInks();
        b.evolveIfReady();
        when(repository.existsByPetPublicIdAndStage(anyString(), anyString())).thenThrow(new IllegalStateException("DB 끊김"));
        assertThatCode(() -> recorder.record(1L, b)).doesNotThrowAnyException();

        Tamagotchi c = babyInZoneWithInks();
        c.evolveIfReady();
        PetFormRecorder rejecting = new PetFormRecorder(repository, clock, r -> { throw new RejectedExecutionException("가득 참"); }, () -> 0.5);
        assertThatCode(() -> rejecting.record(1L, c)).doesNotThrowAnyException();

        PetFormRecorder brokenRandom = new PetFormRecorder(repository, clock, Runnable::run, () -> { throw new IllegalStateException("난수"); });
        Tamagotchi d = babyInZoneWithInks();
        d.evolveIfReady();
        assertThatCode(() -> brokenRandom.record(1L, d)).doesNotThrowAnyException();
        assertThatCode(() -> recorder.record(null, d)).doesNotThrowAnyException();
        assertThatCode(() -> recorder.record(1L, null)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("한 요청에서 두 번 진화하면 두 모습 모두 남는다")
    void twoEvolutions_twoRows() {
        Tamagotchi pet = Tamagotchi.builder().evolutionStage(EvolutionStage.EGG).hunger(50).strength(50).build();
        pet.hatch();
        pet.evolve(EvolutionStage.CHILD);

        recorder.record(1L, pet);

        ArgumentCaptor<PetForm> captor = ArgumentCaptor.forClass(PetForm.class);
        verify(repository, times(2)).saveAndFlush(captor.capture());
        List<String> stages = captor.getAllValues().stream().map(PetForm::getStage).toList();
        assertThat(stages).containsExactly("BABY", "CHILD");
        assertThat(captor.getAllValues().get(1).getHow()).isEqualTo("FORCED");
    }
}
