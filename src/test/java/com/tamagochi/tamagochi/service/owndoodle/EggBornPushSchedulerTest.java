package com.tamagochi.tamagochi.service.owndoodle;

import com.tamagochi.tamagochi.domain.owndoodle.OwnDoodle;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.repository.owndoodle.OwnDoodleRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.push.PushService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 알에서 깨어난 끄적이가 기다린다는 알림: 누구에게 가고 누구에게 안 가는지 (보내는 규칙 자체는 PushServiceTest) */
class EggBornPushSchedulerTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 17, 14, 0);

    private final OwnDoodleRepository doodles = mock(OwnDoodleRepository.class);
    private final TamagotchiRepository pets = mock(TamagotchiRepository.class);
    private final PushService push = mock(PushService.class);
    private final EggBornPushScheduler scheduler = new EggBornPushScheduler(doodles, pets, push, Clock.systemDefaultZone());

    private static OwnDoodle born(long userId, String kind) {
        OwnDoodle d = OwnDoodle.bought(userId, "req-" + userId, null, kind, 0, NOW.minusHours(3));
        d.keep("baby", "public/pets/" + d.getPublicId() + "/baby.abcd1234.png");
        return d;
    }

    private Tamagotchi npc(long userId) {
        Tamagotchi pet = Tamagotchi.builder().evolutionStage(EvolutionStage.BABY).starterId("rabbit").hunger(50).strength(50).build();
        when(pets.findActiveByUserId(userId)).thenReturn(Optional.of(pet));
        return pet;
    }

    @Test
    @DisplayName("깨어났는데 아직 안 데려간 알: 키우는 끄적이 앞으로, 그린 것의 이름을 넣어 하루에 한 번 보낸다")
    void waitingDoodle() {
        OwnDoodle d = born(1, "강아지");
        when(doodles.findByCreatedAtAfterAndBabyKeyIsNotNull(NOW.minusHours(EggBornPushScheduler.WITHIN_HOURS))).thenReturn(List.of(d));
        Tamagotchi pet = npc(1);
        when(push.sendEvent(any(), anyString(), anyString(), anyInt(), any(), anyString())).thenReturn(true);

        assertThat(scheduler.tick(NOW)).isEqualTo(1);
        verify(push).sendEvent(pet, "egg-born", d.getPublicId() + ":2026-12-17", 1, NOW, "강아지");
    }

    @Test
    @DisplayName("이미 데려간 알 · 키우는 끄적이가 없는 사람에게는 안 보낸다")
    void adoptedOrNoPet() {
        OwnDoodle adopted = born(1, "강아지"), noPet = born(2, "고양이");
        when(doodles.findByCreatedAtAfterAndBabyKeyIsNotNull(any())).thenReturn(List.of(adopted, noPet));
        npc(1);
        when(pets.existsByOwnDoodleId(adopted.getPublicId())).thenReturn(true);
        when(pets.findActiveByUserId(2L)).thenReturn(Optional.empty());

        assertThat(scheduler.tick(NOW)).isZero();
        verify(push, never()).sendEvent(any(), anyString(), anyString(), anyInt(), any(), any());
    }

    @Test
    @DisplayName("한 사람에서 터져도 다음 사람은 보낸다")
    void oneFailureDoesNotStopOthers() {
        OwnDoodle bad = born(1, "강아지"), good = born(2, null);
        when(doodles.findByCreatedAtAfterAndBabyKeyIsNotNull(any())).thenReturn(List.of(bad, good));
        when(pets.findActiveByUserId(1L)).thenThrow(new IllegalStateException("DB 터짐"));
        Tamagotchi pet = npc(2);
        when(push.sendEvent(eq(pet), anyString(), anyString(), anyInt(), any(), anyString())).thenReturn(true);

        assertThat(scheduler.tick(NOW)).isEqualTo(1);
        verify(push).sendEvent(eq(pet), eq("egg-born"), anyString(), eq(1), eq(NOW), eq("내가 그린"));
    }

    @Test
    @DisplayName("이름이 없거나 길면 \"내가 그린\"")
    void name() {
        assertThat(EggBornPushScheduler.nameOf(" 강아지 ")).isEqualTo("강아지");
        assertThat(EggBornPushScheduler.nameOf(null)).isEqualTo("내가 그린");
        assertThat(EggBornPushScheduler.nameOf("  ")).isEqualTo("내가 그린");
        assertThat(EggBornPushScheduler.nameOf("아주아주아주아주 긴 이름의 무언가")).isEqualTo("내가 그린");
    }
}
