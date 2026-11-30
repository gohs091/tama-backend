package com.tamagochi.tamagochi.service.tamagotchi;

import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.PetGrowDay;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.repository.tamagotchi.PetGrowDayRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 키운 방향 기록: 부른 자리에서는 메모리에만 더하고, 쓰기는 끄적이 · 날짜 한 줄에 한 번. 어떤 실패도 밖으로 던지지 않는다 */
class PetGrowRecorderTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    /** 테스트에서 시간을 움직이는 시계 (한국 시간) */
    private static final class MutableClock extends Clock {
        Instant now = Instant.parse("2026-11-30T03:00:00Z");   // 한국 시간 11/30 12:00
        @Override public ZoneId getZone() { return KST; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    private final PetGrowDayRepository repository = mock(PetGrowDayRepository.class);
    private final PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
    private final MutableClock clock = new MutableClock();
    private final PetGrowRecorder recorder;

    PetGrowRecorderTest() {
        when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(repository.findByPetPublicIdAndGrowDate(any(), any())).thenReturn(Optional.empty());
        recorder = new PetGrowRecorder(repository, txManager, clock, false);
    }

    private static Tamagotchi pet() {
        return Tamagotchi.builder().evolutionStage(EvolutionStage.BABY).hunger(40).strength(60).build();
    }

    private List<PetGrowDay> saved(int times) {
        ArgumentCaptor<PetGrowDay> captor = ArgumentCaptor.forClass(PetGrowDay.class);
        verify(repository, times(times)).saveAndFlush(captor.capture());
        return captor.getAllValues();
    }

    @Test
    @DisplayName("사냥 다섯 · 트레이닝 둘 · 먹이 셋은 부른 자리에서 쓰지 않고, 쓸 때 한 줄에 한 번 모인다")
    void coalescesIntoOneWrite() {
        Tamagotchi pet = pet();
        for (int i = 0; i < 5; i++) recorder.hunted(1L, pet);
        recorder.trained(1L, pet);
        recorder.trained(1L, pet);
        recorder.cared(1L, pet, 2, 1, null, null);
        recorder.cared(1L, pet, 1, 0, null, null);
        verify(repository, never()).saveAndFlush(any());

        assertThat(recorder.flush()).isEqualTo(1);

        PetGrowDay row = saved(1).get(0);
        assertThat(row.getUserId()).isEqualTo(1L);
        assertThat(row.getPetPublicId()).isEqualTo(pet.getPublicId());
        assertThat(row.getGrowDate()).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(row.getHunts()).isEqualTo(5);
        assertThat(row.getTrainings()).isEqualTo(2);
        assertThat(row.getMeats()).isEqualTo(3);
        assertThat(row.getPills()).isEqualTo(1);
        LocalDateTime noon = LocalDateTime.of(2026, 11, 30, 12, 0);
        assertThat(row.getLastHuntAt()).isEqualTo(noon);
        assertThat(row.getLastTrainAt()).isEqualTo(noon);
        assertThat(row.getLastMeatAt()).isEqualTo(noon);
        assertThat(row.getLastPillAt()).isEqualTo(noon);
        assertThat(row.getStarveSpells()).isZero();

        assertThat(recorder.flush()).isZero();   // 다 썼으면 더 쓸 것이 없다
    }

    @Test
    @DisplayName("이미 있는 그날 줄에는 더하고, 날짜가 바뀌면 새 줄이다. 끄적이가 다르면 줄도 다르다")
    void addsToExistingRow_andSplitsByDayAndPet() {
        Tamagotchi pet = pet();
        PetGrowDay existing = new PetGrowDay(1L, pet.getPublicId(), LocalDate.of(2026, 11, 30), LocalDateTime.of(2026, 11, 30, 9, 0));
        existing.add(4, 0, 0, 0, LocalDateTime.of(2026, 11, 30, 9, 0), null, null, null, 0, 0, 0, 0, LocalDateTime.of(2026, 11, 30, 9, 0));
        when(repository.findByPetPublicIdAndGrowDate(pet.getPublicId(), LocalDate.of(2026, 11, 30))).thenReturn(Optional.of(existing));
        org.springframework.test.util.ReflectionTestUtils.setField(existing, "id", 7L);

        recorder.hunted(1L, pet);
        clock.now = Instant.parse("2026-11-30T15:30:00Z");   // 한국 시간 12/1 00:30
        recorder.hunted(1L, pet);
        recorder.hunted(2L, pet());

        assertThat(recorder.flush()).isEqualTo(3);
        assertThat(existing.getHunts()).isEqualTo(5);
        assertThat(existing.getLastHuntAt()).isEqualTo(LocalDateTime.of(2026, 11, 30, 12, 0));
        List<PetGrowDay> created = saved(2);
        assertThat(created).extracting(PetGrowDay::getGrowDate).containsOnly(LocalDate.of(2026, 12, 1));
        assertThat(created).extracting(PetGrowDay::getUserId).containsExactlyInAnyOrder(1L, 2L);
    }

    @Test
    @DisplayName("먹여서 굶주림 · 기운 없음이 끝났으면 그 구간의 길이를 더하고, 아직 이어지면 더하지 않는다")
    void spellsEndedByCare() {
        Tamagotchi fed = pet();   // 먹인 뒤라 굶주림 표시가 없다
        LocalDateTime wall = LocalDateTime.now();
        recorder.cared(1L, fed, 1, 1, wall.minusMinutes(90), wall.minusMinutes(30));

        Tamagotchi stillEmpty = Tamagotchi.builder().evolutionStage(EvolutionStage.BABY).hunger(100).strength(0)
                .hungryStartedAt(wall.minusMinutes(50)).strengthEmptySince(wall.minusMinutes(50)).build();
        recorder.cared(1L, stillEmpty, 0, 0, wall.minusMinutes(50), wall.minusMinutes(50));   // 도시락이 모자라 여전히 0

        assertThat(recorder.flush()).isEqualTo(1);
        PetGrowDay row = saved(1).get(0);
        assertThat(row.getPetPublicId()).isEqualTo(fed.getPublicId());
        assertThat(row.getStarveSpells()).isEqualTo(1);
        assertThat(row.getStarveMinutes()).isBetween(89L, 91L);
        assertThat(row.getExhaustSpells()).isEqualTo(1);
        assertThat(row.getExhaustMinutes()).isBetween(29L, 31L);
    }

    @Test
    @DisplayName("쓰기가 실패한 몫은 다음에 그사이 몫과 함께 다시 쓰고, 정해진 횟수를 넘기면 버린다")
    void retriesThenDrops() {
        Tamagotchi pet = pet();
        when(repository.saveAndFlush(any())).thenThrow(new IllegalStateException("DB 끊김"));
        recorder.hunted(1L, pet);

        assertThatCode(recorder::flush).doesNotThrowAnyException();   // 1번째 실패
        recorder.hunted(1L, pet);
        assertThatCode(recorder::flush).doesNotThrowAnyException();   // 2번째 실패: 두 마리가 함께
        ArgumentCaptor<PetGrowDay> captor = ArgumentCaptor.forClass(PetGrowDay.class);
        verify(repository, times(2)).saveAndFlush(captor.capture());
        assertThat(captor.getAllValues().get(1).getHunts()).isEqualTo(2);

        recorder.flush();   // 3번째 실패: 버린다
        assertThat(recorder.flush()).isZero();
        verify(repository, times(3)).saveAndFlush(any());
    }

    @Test
    @DisplayName("빠진 값 · 저장소 예외 · 이상한 값에도 밖으로 던지지 않는다")
    void neverThrows() {
        when(repository.findByPetPublicIdAndGrowDate(any(), any())).thenThrow(new IllegalStateException("DB 끊김"));
        assertThatCode(() -> {
            recorder.hunted(null, pet());
            recorder.hunted(1L, null);
            recorder.trained(1L, Tamagotchi.builder().publicId(null).evolutionStage(EvolutionStage.BABY).hunger(0).strength(0).build());
            recorder.cared(1L, null, 1, 1, null, null);
            recorder.cared(1L, pet(), -3, -1, null, null);   // 더할 것이 없다
            recorder.hunted(1L, pet());
            recorder.flush();
            recorder.stop();
        }).doesNotThrowAnyException();
    }
}
