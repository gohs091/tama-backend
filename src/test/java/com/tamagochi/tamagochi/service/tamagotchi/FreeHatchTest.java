package com.tamagochi.tamagochi.service.tamagotchi;

import com.tamagochi.tamagochi.config.FreeHatchClockMigration;
import com.tamagochi.tamagochi.controller.dto.TamagotchiResponse;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.usage.PetEvent;
import com.tamagochi.tamagochi.domain.usage.PetEventType;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.repository.usage.PetEventRepository;
import com.tamagochi.tamagochi.service.point.PointService;
import com.tamagochi.tamagochi.service.promotion.PromotionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

/** 알이 된 뒤 24시간이 지나면 붉은 잉크 없이 깨운다 (알마다 한 번, 서버 시계로 잰다) */
class FreeHatchTest {

    static final class MutableClock extends Clock {
        Instant now = Instant.parse("2026-11-30T03:00:00Z"); // KST 12:00
        void advance(Duration d) { now = now.plus(d); }
        @Override public ZoneId getZone() { return ZoneId.of("Asia/Seoul"); }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    private final MutableClock clock = new MutableClock();
    private TamagotchiRepository repository;
    private PointService pointService;
    private TamagotchiService service;
    private RedrawService redrawService;
    private User user;
    private Tamagotchi pet;

    @BeforeEach
    void setUp() {
        repository = mock(TamagotchiRepository.class);
        pointService = mock(PointService.class);
        service = new TamagotchiService(repository, pointService, mock(TrainingSessionService.class),
                mock(com.tamagochi.tamagochi.service.spar.SparDropService.class), mock(PromotionService.class),
                mock(com.tamagochi.tamagochi.service.membership.PainterMembershipService.class),
                mock(com.tamagochi.tamagochi.service.farm.FarmService.class), mock(com.tamagochi.tamagochi.service.tower.ExpeditionGuard.class),
                mock(com.tamagochi.tamagochi.service.quest.StarterQuestService.class), mock(com.tamagochi.tamagochi.service.usage.UsageRecorder.class),
                mock(PetFormRecorder.class), mock(PetGrowRecorder.class), clock);
        redrawService = new RedrawService(repository, clock, mock(com.tamagochi.tamagochi.service.tower.ExpeditionGuard.class),
                mock(com.tamagochi.tamagochi.service.usage.UsageRecorder.class));
        user = mock(User.class);
        when(user.getId()).thenReturn(1L);
        when(repository.save(any(Tamagotchi.class))).thenAnswer(inv -> inv.getArgument(0));
        // 첫 알을 깨운 뒤 다시 시작한 알: 이제부터 붉은 잉크가 드는 알이다
        pet = service.create(user, null, null);
        when(repository.findActiveByUserId(1L)).thenAnswer(inv -> Optional.of(pet));
        service.hatch(user, "first", true);
        service.reset(user);
        assertThat(pet.getEvolutionStage()).isEqualTo(EvolutionStage.EGG);
        assertThat(pet.hatchFree()).isFalse();
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    @Test
    @DisplayName("알이 된 직후에는 지금처럼 붉은 잉크 1개를 받는다")
    void justBecameEgg_costsRedInk() {
        assertThat(pet.getEggSince()).isEqualTo(now());
        assertThat(pet.hatchFree(now())).isFalse();

        service.hatch(user, "k", true);

        verify(pointService, times(1)).useRedInk(user, Tamagotchi.HATCH_RED_INK, "hatch-" + pet.getPublicId());
        assertThat(pet.getEvolutionStage()).isEqualTo(EvolutionStage.BABY);
    }

    @Test
    @DisplayName("알이 된 직후 붉은 잉크가 모자라면 지금처럼 깨우지 않는다")
    void justBecameEgg_withoutRedInk_fails() {
        doThrow(new IllegalStateException("붉은 잉크가 부족합니다.")).when(pointService).useRedInk(any(), anyInt(), any());

        assertThatThrownBy(() -> service.hatch(user, "k", true)).isInstanceOf(IllegalStateException.class);

        assertThat(pet.getEvolutionStage()).isEqualTo(EvolutionStage.EGG);
    }

    @Test
    @DisplayName("24시간이 지나면 붉은 잉크로 깨우겠다고 보내도 받지 않고 깨운다 (붉은 잉크가 없어도 된다)")
    void after24h_hatchesFree_evenIfAppOffersRedInk() {
        doThrow(new IllegalStateException("붉은 잉크가 부족합니다.")).when(pointService).useRedInk(any(), anyInt(), any());
        clock.advance(Duration.ofHours(24));

        assertThat(pet.hatchFree(now())).isTrue();
        service.hatch(user, "k", true);

        verify(pointService, never()).useRedInk(any(), anyInt(), any());
        assertThat(pet.getEvolutionStage()).isEqualTo(EvolutionStage.BABY);
        assertThat(pet.getEggSince()).isNull();
    }

    @Test
    @DisplayName("경계: 24시간에서 1초 모자라면 붉은 잉크를 받고, 딱 24시간부터 무료다")
    void boundary() {
        clock.advance(Duration.ofHours(24).minusSeconds(1));
        assertThat(pet.hatchFree(now())).isFalse();
        TamagotchiResponse before = TamagotchiResponse.from(pet, now());
        assertThat(before.isHatchFree()).isFalse();
        assertThat(before.getFreeHatchInSeconds()).isEqualTo(1L);

        clock.advance(Duration.ofSeconds(1));
        assertThat(pet.hatchFree(now())).isTrue();
        TamagotchiResponse at = TamagotchiResponse.from(pet, now());
        assertThat(at.isHatchFree()).isTrue();
        assertThat(at.getFreeHatchInSeconds()).isZero();
        assertThat(at.getHatchFreeBy()).isEqualTo("WAITED");
    }

    @Test
    @DisplayName("예전 앱(붉은 잉크를 모른다)은 24시간 전후 모두 지금처럼 받지 않는다")
    void oldApp_unchanged() {
        service.hatch(user, "k", false);

        verify(pointService, never()).useRedInk(any(), anyInt(), any());
        assertThat(pet.getEvolutionStage()).isEqualTo(EvolutionStage.BABY);
    }

    @Test
    @DisplayName("무료는 알마다 한 번: 깨운 뒤 다시 알이 되면 그때부터 다시 24시간을 잰다")
    void becomingEggAgain_restartsClock() {
        clock.advance(Duration.ofHours(30));
        service.hatch(user, "k1", true);            // 기다려서 무료
        verify(pointService, never()).useRedInk(any(), anyInt(), any());

        clock.advance(Duration.ofHours(1));
        service.reset(user);                         // 다시 알
        assertThat(pet.getEggSince()).isEqualTo(now());
        assertThat(pet.hatchFree(now())).isFalse();
        assertThat(pet.freeHatchAt()).isEqualTo(now().plusHours(24));

        service.hatch(user, "k2", true);            // 바로 깨우면 다시 붉은 잉크
        verify(pointService, times(1)).useRedInk(user, Tamagotchi.HATCH_RED_INK, "hatch-" + pet.getPublicId());
    }

    @Test
    @DisplayName("다시 그리기로 알이 돼도 그때부터 다시 잰다 (앞 알에서 기다린 시간은 넘어가지 않는다)")
    void redraw_restartsClock() {
        clock.advance(Duration.ofHours(25));
        service.hatch(user, "k1", true);             // 무료로 깨움
        clock.advance(Duration.ofMinutes(5));

        redrawService.redraw(user);

        assertThat(pet.getEvolutionStage()).isEqualTo(EvolutionStage.EGG);
        assertThat(pet.getEggSince()).isEqualTo(now());
        assertThat(pet.hatchFree(now())).isFalse();
        clock.advance(Duration.ofHours(24));
        assertThat(pet.hatchFree(now())).isTrue();
    }

    @Test
    @DisplayName("같은 알을 두 번 깨우려 하면 두 번째는 알이 아니라서 거절한다 (붉은 잉크도 무료도 한 번)")
    void secondRequestRejected() {
        service.hatch(user, "k", true);
        assertThatThrownBy(() -> service.hatch(user, "k", true)).isInstanceOf(IllegalStateException.class);
        verify(pointService, times(1)).useRedInk(any(), anyInt(), any());
    }

    @Test
    @DisplayName("상태 응답: 무료가 되는 때 · 남은 초 · 기다리는 시간을 싣고, 첫 알은 FIRST_EGG 다")
    void responseFields() {
        TamagotchiResponse r = TamagotchiResponse.from(pet, now());
        assertThat(r.isHatchFree()).isFalse();
        assertThat(r.getHatchFreeBy()).isNull();
        assertThat(r.getFreeHatchAt()).isEqualTo(now().plusHours(24));
        assertThat(r.getFreeHatchInSeconds()).isEqualTo(24 * 3600L);
        assertThat(r.getFreeHatchAfterHours()).isEqualTo(24);
        assertThat(r.getHatchRedInk()).isEqualTo(Tamagotchi.HATCH_RED_INK);

        Tamagotchi first = Tamagotchi.builder().evolutionStage(EvolutionStage.EGG).eggSince(now()).hunger(50).strength(50).build();
        TamagotchiResponse f = TamagotchiResponse.from(first, now());
        assertThat(f.isHatchFree()).isTrue();
        assertThat(f.getHatchFreeBy()).isEqualTo("FIRST_EGG");
        assertThat(f.getFreeHatchAt()).isNull();
        assertThat(f.getFreeHatchInSeconds()).isNull();

        service.hatch(user, "k", true);
        TamagotchiResponse baby = TamagotchiResponse.from(pet, now());
        assertThat(baby.getHatchFreeBy()).isNull();
        assertThat(baby.getFreeHatchAt()).isNull();
    }

    @Test
    @DisplayName("알이 된 시각을 모르는 예전 알: 이번에는 무료가 아니고(지금처럼 붉은 잉크), 처음 본 때부터 24시간을 잰다")
    void legacyEgg_withoutEggSince() {
        Tamagotchi legacy = Tamagotchi.builder().evolutionStage(EvolutionStage.EGG).hatchCount(1).hunger(50).strength(50).build();
        pet = legacy;
        assertThat(legacy.hatchFree(now())).isFalse();
        assertThat(legacy.freeHatchAt()).isNull();

        service.getByUserId(1L);                     // 상태 조회에서 처음 본다
        assertThat(legacy.getEggSince()).isEqualTo(now());
        clock.advance(Duration.ofHours(24));
        assertThat(legacy.hatchFree(now())).isTrue();
    }

    @Test
    @DisplayName("알이 된 시각을 모르는 예전 알을 바로 깨우면 지금처럼 붉은 잉크를 받는다")
    void legacyEgg_hatchCharges() {
        pet = Tamagotchi.builder().evolutionStage(EvolutionStage.EGG).hatchCount(1).hunger(50).strength(50).build();

        service.hatch(user, "k", true);

        verify(pointService, times(1)).useRedInk(any(), anyInt(), any());
    }

    @Test
    @DisplayName("서버가 켜질 때 예전 알 채우기: 다시 시작 · 다시 그리기 기록이 마지막이면 그 시각, 아니면 지금, 첫 알은 만든 시각")
    void migrationPicksKnownTime() {
        PetEventRepository events = mock(PetEventRepository.class);
        FreeHatchClockMigration migration = new FreeHatchClockMigration(repository, events, null, clock);
        LocalDateTime restartAt = now().minusDays(2);
        Tamagotchi legacy = Tamagotchi.builder().user(user).evolutionStage(EvolutionStage.EGG).hatchCount(1).hunger(50).strength(50).build();

        when(events.findFirstByUserIdOrderByIdDesc(1L)).thenReturn(Optional.of(new PetEvent(1L, "old", PetEventType.RESTART, "CHILD", null, restartAt)));
        assertThat(migration.eggSince(legacy, now())).isEqualTo(restartAt);

        when(events.findFirstByUserIdOrderByIdDesc(1L)).thenReturn(Optional.of(new PetEvent(1L, "old", PetEventType.REDRAW, "BABY", null, restartAt)));
        assertThat(migration.eggSince(legacy, now())).isEqualTo(restartAt);

        // 마지막 기록이 깨우기 · 떠남이면 알이 된 때를 모른다: 지금부터
        when(events.findFirstByUserIdOrderByIdDesc(1L)).thenReturn(Optional.of(new PetEvent(1L, "old", PetEventType.HATCH, "BABY", null, restartAt)));
        assertThat(migration.eggSince(legacy, now())).isEqualTo(now());
        when(events.findFirstByUserIdOrderByIdDesc(1L)).thenReturn(Optional.empty());
        assertThat(migration.eggSince(legacy, now())).isEqualTo(now());

        LocalDateTime created = now().minusDays(5);
        Tamagotchi first = Tamagotchi.builder().user(user).evolutionStage(EvolutionStage.EGG).createdAt(created).hunger(50).strength(50).build();
        assertThat(migration.eggSince(first, now())).isEqualTo(created);
    }
}
