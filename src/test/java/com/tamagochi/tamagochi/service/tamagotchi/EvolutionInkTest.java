package com.tamagochi.tamagochi.service.tamagotchi;

import com.tamagochi.tamagochi.controller.dto.TamagotchiResponse;
import com.tamagochi.tamagochi.domain.owndoodle.OwnDoodle;
import com.tamagochi.tamagochi.domain.point.PointWallet;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.LevelRules;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.owndoodle.OwnDoodleRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.owndoodle.OwnDoodlePainter;
import com.tamagochi.tamagochi.service.owndoodle.OwnDoodleService;
import com.tamagochi.tamagochi.service.point.PointService;
import com.tamagochi.tamagochi.service.promotion.PromotionService;
import com.tamagochi.tamagochi.service.storage.PetImage;
import com.tamagochi.tamagochi.service.storage.PetImageStore;
import com.tamagochi.tamagochi.service.usage.UsageRecorder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EvolutionInkTest {

    private final TamagotchiRepository repository = mock(TamagotchiRepository.class);
    private final PointService pointService = mock(PointService.class);
    private final UsageRecorder recorder = mock(UsageRecorder.class);
    private final PetFormRecorder formRecorder = mock(PetFormRecorder.class);
    private final OwnDoodleRepository doodles = mock(OwnDoodleRepository.class);
    private final List<String> painted = new ArrayList<>();
    private final User user = mock(User.class);
    private int balance;
    private TamagotchiService service;
    private EvolutionGaugeClaimService claimService;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        when(user.getId()).thenReturn(1L);
        when(pointService.getWallet(user)).thenAnswer(inv -> PointWallet.builder().balance(balance).build());
        OwnDoodlePainter painter = new OwnDoodlePainter() {
            @Override public boolean ready() { return true; }
            @Override public void paint(String id) { painted.add(id); }
            @Override public String read(PetImage sketch) { return null; }
        };
        PetImageStore store = new PetImageStore() {
            @Override public boolean enabled() { return true; }
            @Override public String put(String publicId, String stage, PetImage image) { return PetImage.key(publicId, stage, image); }
            @Override public Optional<String> url(String key) { return Optional.ofNullable(key); }
        };
        OwnDoodleService ownDoodles = new OwnDoodleService(doodles, repository, pointService, store, painter, mock(com.tamagochi.tamagochi.service.storage.PetImageFetcher.class),
                mock(TamagotchiService.class), mock(com.tamagochi.tamagochi.repository.owndoodle.EggSketchRepository.class), Clock.systemDefaultZone(), 27);
        ObjectProvider<OwnDoodleService> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(ownDoodles);
        EvolutionInk ink = new EvolutionInk(pointService, provider);
        service = new TamagotchiService(repository, pointService, mock(TrainingSessionService.class),
                mock(com.tamagochi.tamagochi.service.spar.SparDropService.class), mock(PromotionService.class),
                mock(com.tamagochi.tamagochi.service.membership.PainterMembershipService.class),
                mock(com.tamagochi.tamagochi.service.farm.FarmService.class), mock(com.tamagochi.tamagochi.service.tower.ExpeditionGuard.class),
                mock(com.tamagochi.tamagochi.service.quest.StarterQuestService.class), recorder, formRecorder, mock(PetGrowRecorder.class), Clock.systemDefaultZone(),
                mock(com.tamagochi.tamagochi.service.economy.DailyPlayService.class), com.tamagochi.tamagochi.domain.economy.EconomyRules.legacy(), ink);
        claimService = new EvolutionGaugeClaimService(repository, recorder, formRecorder, ink);
    }

    private Tamagotchi keep(Tamagotchi pet) {
        when(repository.findActiveByUserId(1L)).thenReturn(Optional.of(pet));
        return pet;
    }

    private static Tamagotchi baby(int level, int pendingExp) {
        return Tamagotchi.builder().evolutionStage(EvolutionStage.BABY).hunger(50).strength(50)
                .level(level).exp(0).stageStartLevel(LevelRules.START_LEVEL).pendingExp(pendingExp)
                .weightDg(LevelRules.START_WEIGHT_DG).might(0).build();
    }

    @Test
    @DisplayName("직접 진화: 스케치는 잉크 1500 을 받고 진화한다. 같은 끄적이 · 단계의 값은 한 번 (다시 불러도 구간이 아니라 받지 않는다)")
    void evolveCharges() {
        balance = 1500;
        Tamagotchi pet = keep(baby(LevelRules.zoneStart(EvolutionStage.BABY), 0));
        service.evolve(user);
        assertThat(pet.getEvolutionStage()).isEqualTo(EvolutionStage.CHILD);
        verify(pointService).usePoint(user, 1500, "evolve-ink-" + pet.getPublicId() + "-CHILD");

        assertThatThrownBy(() -> service.evolve(user)).isInstanceOf(IllegalStateException.class).isNotInstanceOf(CodedException.class);
        verify(pointService, times(1)).usePoint(any(), anyInt(), anyString());
        assertThat(EvolutionInk.key(pet, EvolutionStage.CHILD)).isNotEqualTo(EvolutionInk.key(pet, EvolutionStage.ADULT));
    }

    @Test
    @DisplayName("직접 진화: 잉크가 모자라면 NOT_ENOUGH_INK 로 거절하고 진화하지 않는다. 구간이 아니면 예전처럼 값 없이 거절")
    void evolveNotEnough() {
        balance = 1499;
        Tamagotchi pet = keep(baby(LevelRules.zoneStart(EvolutionStage.BABY), 0));
        assertThatThrownBy(() -> service.evolve(user)).isInstanceOf(CodedException.class).extracting("code").isEqualTo("NOT_ENOUGH_INK");
        assertThat(pet.getEvolutionStage()).isEqualTo(EvolutionStage.BABY);

        keep(baby(LevelRules.START_LEVEL, 0));
        balance = 100_000;
        assertThatThrownBy(() -> service.evolve(user)).isInstanceOf(IllegalStateException.class).isNotInstanceOf(CodedException.class);
        verify(pointService, never()).usePoint(any(), anyInt(), anyString());
    }

    @Test
    @DisplayName("저절로 진화(경험치 받기로 구간 끝을 넘김): 잉크가 모자라면 진화하지 않고 레벨이 구간 끝에서 멈춘다(경험치는 쌓인다). 잉크가 있으면 받고 진화한다")
    void autoEvolveGate() {
        int end = LevelRules.zoneEnd(EvolutionStage.BABY);
        balance = 0;
        Tamagotchi pet = keep(baby(end, LevelRules.ZONE_EXP_PER_LEVEL * 3));
        claimService.claim(user);
        assertThat(pet.getEvolutionStage()).isEqualTo(EvolutionStage.BABY);
        assertThat(pet.level()).isEqualTo(end);
        assertThat(pet.exp()).isEqualTo(LevelRules.ZONE_EXP_PER_LEVEL * 3);
        assertThat(pet.isEvolutionReady()).isTrue();
        verify(pointService, never()).usePoint(any(), anyInt(), anyString());

        Tamagotchi next = keep(baby(end, LevelRules.ZONE_EXP_PER_LEVEL));
        balance = 1500;
        claimService.claim(user);
        assertThat(next.getEvolutionStage()).isEqualTo(EvolutionStage.CHILD);
        verify(pointService).usePoint(user, 1500, "evolve-ink-" + next.getPublicId() + "-CHILD");
    }

    @Test
    @DisplayName("저절로 진화도 끼워 두지 않으면(개발용 레벨 업) 예전처럼 값 없이 진화한다")
    void devLevelUpIsFree() {
        balance = 0;
        Tamagotchi pet = keep(baby(LevelRules.zoneEnd(EvolutionStage.BABY), 0));
        service.devLevelUp(user);
        assertThat(pet.getEvolutionStage()).isEqualTo(EvolutionStage.CHILD);
        verify(pointService, never()).usePoint(any(), anyInt(), anyString());
    }

    @Test
    @DisplayName("나만의 끄적이가 진화하면: 잉크를 받고, 그 끄적이의 그림 묶음이 스케치까지 자라 그리기를 시작한다")
    void ownDoodleGrows() {
        balance = 2000;
        OwnDoodle d = OwnDoodle.bought(1L, "req-0001", null, 0, LocalDateTime.of(2026, 12, 12, 9, 0));
        d.keep("baby", "public/pets/x/baby.png");
        d.ready(LocalDateTime.of(2026, 12, 12, 9, 1));
        when(doodles.findByPublicId(d.getPublicId())).thenReturn(Optional.of(d));
        Tamagotchi pet = keep(Tamagotchi.builder().evolutionStage(EvolutionStage.EGG).hunger(50).strength(50)
                .level(LevelRules.zoneStart(EvolutionStage.BABY)).exp(0).stageStartLevel(LevelRules.START_LEVEL).pendingExp(0)
                .weightDg(LevelRules.START_WEIGHT_DG).might(0).build());
        pet.adoptOwnDoodle(d);
        pet.hatch();
        org.springframework.test.util.ReflectionTestUtils.setField(pet, "level", LevelRules.zoneStart(EvolutionStage.BABY));
        org.springframework.test.util.ReflectionTestUtils.setField(pet, "stageStartLevel", LevelRules.START_LEVEL);

        service.evolve(user);
        assertThat(pet.getEvolutionStage()).isEqualTo(EvolutionStage.CHILD);
        verify(pointService).usePoint(user, 1500, "evolve-ink-" + pet.getPublicId() + "-CHILD");
        assertThat(d.getPaintUpTo()).isEqualTo(1);
        assertThat(d.getStatus()).isEqualTo(OwnDoodle.PAINTING);
        assertThat(d.missing()).containsExactly("child", "child-back", "child-thumb");
        assertThat(painted).containsExactly(d.getPublicId());
    }

    @Test
    @DisplayName("상태 응답의 evolveInk: 낙서 1500 · 스케치 2000, 다음 진화가 없으면(알 · 완성작) null")
    void responseEvolveInk() {
        assertThat(TamagotchiResponse.from(baby(LevelRules.START_LEVEL, 0)).getEvolveInk()).isEqualTo(1500);
        assertThat(TamagotchiResponse.from(Tamagotchi.builder().evolutionStage(EvolutionStage.CHILD).build()).getEvolveInk()).isEqualTo(2000);
        assertThat(TamagotchiResponse.from(Tamagotchi.builder().evolutionStage(EvolutionStage.ADULT).build()).getEvolveInk()).isNull();
        assertThat(TamagotchiResponse.from(Tamagotchi.builder().evolutionStage(EvolutionStage.EGG).build()).getEvolveInk()).isNull();
    }

    @Test
    @DisplayName("마을 끄적이는 진화에 검은 잉크를 받지 않는다: 값이 0 이고, 잉크가 없어도 진화하며 지갑에서 빠지지 않는다")
    void villageDoodleEvolvesFree() {
        Tamagotchi village = Tamagotchi.builder().evolutionStage(EvolutionStage.BABY).starterId("rabbit").build();
        assertThat(village.evolveInk(EvolutionStage.CHILD)).isZero();
        assertThat(village.evolveInk(EvolutionStage.ADULT)).isZero();
        assertThat(TamagotchiResponse.from(village).getEvolveInk()).isZero();
        balance = 0;
        new EvolutionInk(pointService, mock(ObjectProvider.class)).pay(user, village, EvolutionStage.CHILD);
        org.mockito.Mockito.verify(pointService, org.mockito.Mockito.never()).usePoint(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyString());
    }
}
