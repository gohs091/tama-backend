package com.tamagochi.tamagochi.service.tamagotchi;

import com.tamagochi.tamagochi.config.FreeHatchClockMigration;
import com.tamagochi.tamagochi.controller.dto.TamagotchiResponse;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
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
                mock(PetFormRecorder.class), mock(PetGrowRecorder.class), clock,
                mock(com.tamagochi.tamagochi.service.economy.DailyPlayService.class), com.tamagochi.tamagochi.domain.economy.EconomyRules.legacy(), new EvolutionInk(pointService, mock(org.springframework.beans.factory.ObjectProvider.class)));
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
    @DisplayName("나만의 끄적이를 데려온 알은 첫 알이 아니고 24시간이 안 지났어도 붉은 잉크 없이 깨운다 (스타팅을 키우다 바꿔 데려온 경우)")
    void ownDoodleEgg_hatchesFree() {
        doThrow(new IllegalStateException("붉은 잉크가 부족합니다.")).when(pointService).useRedInk(any(), anyInt(), any());
        com.tamagochi.tamagochi.domain.owndoodle.OwnDoodle d = com.tamagochi.tamagochi.domain.owndoodle.OwnDoodle.bought(1L, "req-0001", null, 0, now());
        d.keep("baby", "public/pets/x/baby.png");
        d.ready(now());
        pet.adoptOwnDoodle(d);
        assertThat(pet.hatchFree(now())).isTrue();

        service.hatch(user, "k", true);

        verify(pointService, never()).useRedInk(any(), anyInt(), any());
        assertThat(pet.getEvolutionStage()).isEqualTo(EvolutionStage.BABY);
        assertThat(pet.getBabyImageKey()).isEqualTo("public/pets/x/baby.png");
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

    private Tamagotchi legacyEgg(long id) {
        // 배포 전부터 알이던 끄적이: 첫 알이 아니고(붉은 잉크가 드는 알) 알이 된 시각이 없다
        return Tamagotchi.builder().id(id).user(user).evolutionStage(EvolutionStage.EGG).hatchCount(1).hunger(50).strength(50).build();
    }

    @Test
    @DisplayName("배포 전부터 알이던 끄적이: 상태 조회에서 이미 기다린 것으로 채워 바로 무료로 보인다 (WAITED, 남은 0초)")
    void legacyEgg_viaGet_freeRightAway() {
        Tamagotchi legacy = legacyEgg(7L);
        pet = legacy;

        service.getByUserId(1L);

        assertThat(legacy.getEggSince()).isEqualTo(now().minusHours(24));
        assertThat(legacy.hatchFree(now())).isTrue();
        TamagotchiResponse r = TamagotchiResponse.from(legacy, now());
        assertThat(r.isHatchFree()).isTrue();
        assertThat(r.getHatchFreeBy()).isEqualTo("WAITED");
        assertThat(r.getFreeHatchInSeconds()).isZero();
    }

    @Test
    @DisplayName("배포 전부터 알이던 끄적이를 바로 깨우면 붉은 잉크 없이 깨어나고 붉은 잉크가 줄지 않는다 (잉크가 0개여도)")
    void legacyEgg_hatchesFreeRightAway() {
        doThrow(new IllegalStateException("붉은 잉크가 부족합니다.")).when(pointService).useRedInk(any(), anyInt(), any());
        pet = legacyEgg(7L);

        service.hatch(user, "k", true);

        verify(pointService, never()).useRedInk(any(), anyInt(), any());
        assertThat(pet.getEvolutionStage()).isEqualTo(EvolutionStage.BABY);
    }

    @Test
    @DisplayName("배포 전 알의 무료는 한 번뿐: 깨운 뒤 다시 알이 되면 24시간을 기다린다")
    void legacyEgg_freeOnlyOnce() {
        pet = legacyEgg(7L);
        service.hatch(user, "k1", true);             // 무료
        clock.advance(Duration.ofMinutes(10));

        service.reset(user);                          // 다시 알
        assertThat(pet.getEggSince()).isEqualTo(now());
        assertThat(pet.hatchFree(now())).isFalse();
        service.getByUserId(1L);                      // 시각이 있으니 조회해도 바뀌지 않는다
        assertThat(pet.getEggSince()).isEqualTo(now());

        service.hatch(user, "k2", true);
        verify(pointService, times(1)).useRedInk(user, Tamagotchi.HATCH_RED_INK, "hatch-" + pet.getPublicId());
    }

    @Test
    @DisplayName("서버가 켜질 때: 시각이 없는 알은 사건 기록을 보지 않고 모두 이미 기다린 것으로 채운다 (시각이 있는 알은 그대로)")
    void migrationFillsAllAsWaited() {
        org.springframework.transaction.support.TransactionTemplate tx = mock(org.springframework.transaction.support.TransactionTemplate.class);
        when(tx.execute(any())).thenAnswer(inv -> ((org.springframework.transaction.support.TransactionCallback<?>) inv.getArgument(0)).doInTransaction(null));
        Tamagotchi a = legacyEgg(3L), b = legacyEgg(9L);
        when(repository.findTop500ByEvolutionStageAndEggSinceIsNullAndIdGreaterThanOrderByIdAsc(EvolutionStage.EGG, 0L)).thenReturn(java.util.List.of(a, b));
        when(repository.findTop500ByEvolutionStageAndEggSinceIsNullAndIdGreaterThanOrderByIdAsc(EvolutionStage.EGG, 9L)).thenReturn(java.util.List.of());

        int filled = new FreeHatchClockMigration(repository, tx, clock).backfill();

        assertThat(filled).isEqualTo(2);
        assertThat(a.getEggSince()).isEqualTo(now().minusHours(24));
        assertThat(a.hatchFree(now())).isTrue();
        assertThat(b.hatchFree(now())).isTrue();
        // 이미 시각이 있는 알(배포 뒤에 된 알)에는 손대지 않는다
        assertThat(pet.markLegacyEggIfMissing(now())).isFalse();
        assertThat(pet.hatchFree(now())).isFalse();
    }

    @Test
    @DisplayName("배포 뒤에 알이 되는 길(만들기 · 다시 시작 · 없을 때 다시 시작 · 다시 그리기)은 모두 시각을 적어, 바로 무료가 되지 않는다")
    void newEggs_alwaysGetEggSince() {
        // 다시 시작 (setUp 에서 이미 했다)
        assertThat(pet.getEggSince()).isEqualTo(now());
        assertThat(pet.hatchFree(now())).isFalse();

        // 다시 그리기
        service.hatch(user, "k1", true);
        clock.advance(Duration.ofMinutes(1));
        redrawService.redraw(user);
        assertThat(pet.getEggSince()).isEqualTo(now());
        service.getByUserId(1L);
        assertThat(pet.hatchFree(now())).isFalse();

        // 처음 만들기 · 끄적이가 없을 때 다시 시작
        assertThat(service.create(user, null, null).getEggSince()).isEqualTo(now());
        when(repository.findActiveByUserId(2L)).thenReturn(Optional.empty());
        User other = mock(User.class);
        when(other.getId()).thenReturn(2L);
        assertThat(service.reset(other).getEggSince()).isEqualTo(now());
    }

    @Test
    @DisplayName("알을 만드는 코드는 정해진 두 곳(만들기 · reset)뿐이다: 새 길을 더하면 egg_since 를 적고 이 목록을 고친다 (안 적으면 배포 전 알로 보여 바로 무료가 된다)")
    void eggCreatingCodeIsKnown() throws java.io.IOException {
        java.util.regex.Pattern makesEgg = java.util.regex.Pattern.compile(
                "evolutionStage\\(\\s*EvolutionStage\\.EGG\\s*\\)|evolutionStage\\s*=\\s*EvolutionStage\\.EGG|evolve\\(\\s*EvolutionStage\\.EGG\\s*\\)");
        java.util.List<String> found = new java.util.ArrayList<>();
        try (var files = java.nio.file.Files.walk(java.nio.file.Path.of("src/main/java"))) {
            for (java.nio.file.Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                for (String line : java.nio.file.Files.readAllLines(f)) {
                    if (makesEgg.matcher(line).find()) found.add(f.getFileName().toString());
                }
            }
        }
        assertThat(found).containsExactlyInAnyOrder("TamagotchiService.java", "Tamagotchi.java");
    }
}
