package com.tamagochi.tamagochi.service.duel;

import com.tamagochi.tamagochi.controller.dto.DuelRequest;
import com.tamagochi.tamagochi.domain.duel.DuelResult;
import com.tamagochi.tamagochi.repository.duel.DuelResultRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Optional;
import java.util.concurrent.RejectedExecutionException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 결과 기록기: 하루 상한 · 글자 다듬기 · 실패를 밖으로 던지지 않기 (실행기는 바로 도는 것으로 바꿔 본다) */
class DuelResultRecorderTest {

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-01T15:30:00Z"), ZoneId.of("Asia/Seoul")); // KST 12-02 00:30
    private final DuelResultRepository repo = mock(DuelResultRepository.class);
    private final TamagotchiRepository pets = mock(TamagotchiRepository.class);

    private DuelResultRecorder recorder() {
        when(pets.findActiveByUserId(anyLong())).thenReturn(Optional.empty());
        return new DuelResultRecorder(repo, pets, clock, Runnable::run);
    }

    private static DuelRequest req() {
        DuelRequest r = new DuelRequest();
        r.setWon(true);
        r.setTurns(9);
        return r;
    }

    @Test
    @DisplayName("한국 날짜로 오늘 이미 상한만큼 받았으면 버린다 (오늘 0시부터 센다)")
    void dailyCap() {
        when(repo.countByUserIdAndCreatedAtGreaterThanEqual(eq(7L), eq(LocalDateTime.of(2026, 12, 2, 0, 0))))
                .thenReturn((long) DuelResultRecorder.DAILY_CAP);
        recorder().record(7L, req());
        verify(repo, never()).save(any());
    }

    @Test
    @DisplayName("상한 아래면 적는다")
    void underCap() {
        when(repo.countByUserIdAndCreatedAtGreaterThanEqual(anyLong(), any())).thenReturn((long) DuelResultRecorder.DAILY_CAP - 1);
        recorder().record(7L, req());
        verify(repo).save(any(DuelResult.class));
    }

    @Test
    @DisplayName("저장 실패 · 실행기 거절은 밖으로 던지지 않는다")
    void neverThrows() {
        when(repo.countByUserIdAndCreatedAtGreaterThanEqual(anyLong(), any())).thenThrow(new RuntimeException("DB"));
        assertThat(recorder().record(7L, req())).isTrue();
        DuelResultRecorder full = new DuelResultRecorder(repo, pets, clock, r -> { throw new RejectedExecutionException("가득"); });
        assertThat(full.record(7L, req())).isFalse();
        assertThat(full.record(null, req())).isFalse();
        assertThat(full.record(7L, null)).isFalse();
    }

    @Test
    @DisplayName("글자는 영문 · 숫자 · 기호 몇 개만, 길이를 넘으면 비운다. 주머니는 다섯 칸을 쉼표로")
    void cleaning() {
        assertThat(DuelResultRecorder.word("spar-fly_03", 60)).isEqualTo("spar-fly_03");
        assertThat(DuelResultRecorder.word("이름", 60)).isNull();
        assertThat(DuelResultRecorder.word("x".repeat(21), 20)).isNull();
        assertThat(DuelResultRecorder.pockets(Arrays.asList("border", null, "ice"))).isEqualTo("border,,ice,,");
        assertThat(DuelResultRecorder.pockets(Arrays.asList("a b", "ok", null, null, null, "sixth"))).isEqualTo(",ok,,,");
        assertThat(DuelResultRecorder.pockets(null)).isNull();
    }
}
