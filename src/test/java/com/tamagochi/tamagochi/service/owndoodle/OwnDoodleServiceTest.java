package com.tamagochi.tamagochi.service.owndoodle;

import com.tamagochi.tamagochi.domain.owndoodle.EggSketch;
import com.tamagochi.tamagochi.domain.owndoodle.OwnDoodle;
import com.tamagochi.tamagochi.domain.point.PointWallet;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.PetStatus;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.owndoodle.EggSketchRepository;
import com.tamagochi.tamagochi.repository.owndoodle.OwnDoodleRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.point.PointService;
import com.tamagochi.tamagochi.service.storage.PetImage;
import com.tamagochi.tamagochi.service.storage.PetImageStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 나만의 끄적이 보관함: 값을 한 번만 받고, 값을 받은 뒤에만 그리고, 그린 끄적이를 다시 데려온다.
 * 12/12: 첫 한 마리는 값이 없고(알 깨우기), 그림은 아껴 그린다 (깨어날 때 낙서 한 장, 자랄 때 그 단계의 세 장).
 * 스프링 문맥 없이 돈다 (테스트 문맥 수의 한계 때문에: build.gradle.kts 의 설명). 저장소 · 지갑 · 그리는 일은 가짜다.
 */
class OwnDoodleServiceTest {

    /** 1x1 PNG */
    private static final String SKETCH = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==";
    private static final int PRICE = 27;
    /** 서비스 시계: 2026-12-06 21:00 (한국) */
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 6, 21, 0);

    private final OwnDoodleRepository doodles = mock(OwnDoodleRepository.class);
    private final TamagotchiRepository pets = mock(TamagotchiRepository.class);
    private final PointService points = mock(PointService.class);
    private final EggSketchRepository eggs = mock(EggSketchRepository.class);
    private final FakeStore store = new FakeStore();
    private final FakePainter painter = new FakePainter();
    private final List<OwnDoodle> saved = new ArrayList<>();
    private final List<EggSketch> eggRows = new ArrayList<>();
    private final User user = User.builder().id(7L).tossUserId("toss_7").build();
    private OwnDoodleService service;
    private int redInk = 30;

    @BeforeEach
    void setUp() {
        service = new OwnDoodleService(doodles, pets, points, store, painter, Clock.fixed(Instant.parse("2026-12-06T12:00:00Z"), ZoneId.of("Asia/Seoul")), PRICE);
        when(doodles.save(any(OwnDoodle.class))).thenAnswer(inv -> { saved.add(inv.getArgument(0)); return inv.getArgument(0); });
        when(doodles.findByUserIdAndRequestId(eq(7L), anyString())).thenAnswer(inv -> saved.stream().filter(d -> d.getRequestId().equals(inv.getArgument(1))).findFirst());
        when(doodles.findByPublicId(anyString())).thenAnswer(inv -> saved.stream().filter(d -> d.getPublicId().equals(inv.getArgument(0))).findFirst());
        when(doodles.findByUserIdOrderByIdDesc(7L)).thenAnswer(inv -> List.copyOf(saved));
        when(doodles.countByUserId(7L)).thenAnswer(inv -> saved.stream().filter(d -> d.getUserId().equals(7L)).count());
        when(points.getWallet(user)).thenAnswer(inv -> PointWallet.builder().redInk(redInk).build());
        when(eggs.findByUserId(7L)).thenAnswer(inv -> eggRows.stream().findFirst());
        when(eggs.save(any(EggSketch.class))).thenAnswer(inv -> { eggRows.add(inv.getArgument(0)); return inv.getArgument(0); });
        when(eggs.deleteByUserId(7L)).thenAnswer(inv -> { long n = eggRows.size(); eggRows.clear(); return n; });
        service.useEggs(eggs);
    }

    /** 그리는 일이 한 것처럼: 지금 그릴 것을 다 올리고 끝났다고 알린다 */
    private void paintAll(String id) {
        OwnDoodleViews.Job job = service.job(id).orElseThrow();
        for (String slot : job.missing()) service.painted(id, slot, "public/pets/" + id + "/" + slot + ".abcd1234.png", OwnDoodle.STAGES.contains(slot) ? "right" : null);
        service.named(id, "까마귀");
        service.finished(id);
    }

    /** 이미 한 마리가 있는 사람 (다음 것부터 값이 있다) */
    private void haveOne() {
        saved.add(OwnDoodle.bought(7L, "req-old-0001", null, 0, NOW));
    }

    /** 예전 끄적이처럼 아홉 장을 한꺼번에 그리게 한다 (paint_up_to 가 비어 있던 행) */
    private static void legacy(OwnDoodle d) {
        ReflectionTestUtils.setField(d, "paintUpTo", null);
    }

    @Test
    @DisplayName("아껴 그리기: 처음에는 낙서 옆모습 한 장. 자라면(grow) 그 단계의 옆모습 · 뒷모습 · 큰 그림을 더하고, 내리지는 않는다. 예전 끄적이(null)는 아홉 장 그대로")
    void neededMissingGrow() {
        OwnDoodle d = OwnDoodle.bought(7L, "req-0001", null, 0, NOW);
        assertThat(d.getPaintUpTo()).isZero();
        assertThat(d.needed()).containsExactly("baby");
        assertThat(d.missing()).containsExactly("baby");
        assertThat(d.grow(0)).isFalse();
        d.keep("baby", "k-baby");
        d.ready(NOW);
        assertThat(d.isReady()).isTrue();

        assertThat(d.grow(1)).isTrue();   // 다 그려 둔 것에 새로 그릴 것: 다시 그리는 중
        assertThat(d.getStatus()).isEqualTo(OwnDoodle.PAINTING);
        assertThat(d.needed()).containsExactly("baby", "child", "child-back", "child-thumb");
        assertThat(d.missing()).containsExactly("child", "child-back", "child-thumb");
        assertThatThrownBy(() -> d.ready(NOW)).isInstanceOf(IllegalStateException.class);
        assertThat(d.grow(1)).isFalse();
        assertThat(d.grow(0)).isFalse();
        assertThat(d.getPaintUpTo()).isEqualTo(1);   // 내리지 않는다
        for (String s : List.of("child", "child-back", "child-thumb")) d.keep(s, "k-" + s);
        d.ready(NOW);

        assertThat(d.grow(2)).isTrue();
        assertThat(d.missing()).containsExactly("adult", "adult-back", "adult-thumb");
        assertThat(d.needed()).hasSize(7).doesNotContain("baby-back", "baby-thumb");
        assertThat(d.grow(5)).isFalse();
        assertThat(d.getPaintUpTo()).isEqualTo(2);

        // 그리는 중에 자라면 칸만 올리고(그리는 쪽이 끝낼 때 이어 그린다) false
        OwnDoodle painting = OwnDoodle.bought(7L, "req-0002", null, 0, NOW);
        assertThat(painting.grow(1)).isFalse();
        assertThat(painting.missing()).containsExactly("baby", "child", "child-back", "child-thumb");

        // 예전 끄적이: 아홉 장 다 있어야 하고, 자라도 바뀌지 않는다
        OwnDoodle old = OwnDoodle.bought(7L, "req-0003", null, 0, NOW);
        legacy(old);
        assertThat(old.needed()).isEqualTo(OwnDoodle.SLOTS);
        assertThat(old.missing()).hasSize(9);
        assertThat(old.grow(2)).isFalse();
        assertThat(old.getPaintUpTo()).isNull();
    }

    @Test
    @DisplayName("이야기로 잠그지 않는다: 첫 한 마리는 값이 없고(붉은 잉크가 없어도), 두 번째부터 27")
    void firstFreeNoLock() {
        redInk = 0;
        assertThat(service.shelf(user)).satisfies(s -> { assertThat(s.locked()).isFalse(); assertThat(s.price()).isZero(); });
        OwnDoodleViews.Item item = service.buy(user, SKETCH, "req-free1");
        assertThat(item.status()).isEqualTo("PAINTING");
        assertThat(saved.get(0).getPaidRedInk()).isZero();
        verify(points, never()).useRedInk(any(), anyInt(), anyString());

        assertThat(service.shelf(user)).satisfies(s -> { assertThat(s.locked()).isFalse(); assertThat(s.price()).isEqualTo(PRICE); });
        assertThatThrownBy(() -> service.buy(user, SKETCH, "req-paid2")).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "NOT_ENOUGH_RED_INK");
        redInk = 30;
        String paid = service.buy(user, SKETCH, "req-paid2").id();
        verify(points).useRedInk(user, PRICE, "own-doodle-" + paid);
    }

    @Test
    @DisplayName("첫날 그린 알 속 밑그림: 맡기면 그린 때와 함께 되찾을 수 있고(다시 맡기면 바뀐다), 이상한 그림은 거절, 숨을 불어넣으면(사면) 지운다")
    void eggSketch() {
        assertThat(service.egg(user)).isNull();
        service.keepEgg(user, SKETCH, SKETCH);
        assertThat(service.egg(user)).isEqualTo(new OwnDoodleViews.Egg(SKETCH, SKETCH, "2026-12-06T21:00"));
        String other = SKETCH.replace("png", "jpeg");
        service.keepEgg(user, other, SKETCH);
        assertThat(eggRows).hasSize(1);
        assertThat(service.egg(user).sketch()).isEqualTo(other);
        assertThatThrownBy(() -> service.keepEgg(user, "hello", SKETCH)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "NO_SKETCH");
        assertThatThrownBy(() -> service.keepEgg(user, SKETCH, null)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "NO_SKETCH");
        service.buy(user, SKETCH, "req-egg-1");
        verify(eggs).deleteByUserId(7L);
    }

    @Test
    @DisplayName("알 깨우기: 아침(morning)은 그린 다음 날부터, 광고 · iOS 는 바로. 값 없이 낙서 한 장만 그리고 알은 지운다")
    void hatch() {
        assertThatThrownBy(() -> service.hatch(user, "req-hatch1", "ad", null, null)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "NO_EGG");
        eggRows.add(EggSketch.of(7L, SKETCH, SKETCH, LocalDateTime.of(2026, 12, 6, 8, 0)));   // 오늘 아침에 그렸다
        assertThatThrownBy(() -> service.hatch(user, "req-hatch1", "morning", null, null)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "EGG_NOT_YET");
        assertThatThrownBy(() -> service.hatch(user, "req-hatch1", "night", null, null)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "BAD_VIA");
        assertThat(saved).isEmpty();

        redInk = 0;
        OwnDoodleViews.Item item = service.hatch(user, "req-hatch1", "ad", "knight", "고양이");
        assertThat(item.status()).isEqualTo("PAINTING");
        assertThat(item.kind()).isEqualTo("고양이");
        assertThat(item).extracting(OwnDoodleViews.Item::painted, OwnDoodleViews.Item::total).containsExactly(0, 1);
        assertThat(saved).hasSize(1);
        assertThat(saved.get(0)).satisfies(d -> {
            assertThat(d.getPaidRedInk()).isZero();
            assertThat(d.getFaction()).isEqualTo("knight");
            assertThat(d.getSketchKey()).contains("/sketch.");
        });
        assertThat(service.job(item.id()).orElseThrow().missing()).containsExactly("baby");
        assertThat(painter.asked).containsExactly(item.id());
        assertThat(eggRows).isEmpty();
        verify(points, never()).useRedInk(any(), anyInt(), anyString());

        // 같은 요청이 다시 오면 그 끄적이 (알이 없어도). 다른 요청은 이미 깨어났다
        assertThat(service.hatch(user, "req-hatch1", "ad", null, null).id()).isEqualTo(item.id());
        eggRows.add(EggSketch.of(7L, SKETCH, SKETCH, LocalDateTime.of(2026, 12, 5, 23, 0)));
        assertThatThrownBy(() -> service.hatch(user, "req-hatch2", "morning", null, null)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "ALREADY_HATCHED");
        assertThat(saved).hasSize(1);
        assertThat(painter.asked).hasSize(1);
    }

    @Test
    @DisplayName("알 깨우기: 어제 그린 알은 아침(morning)에 깨어난다. iOS 도 바로 된다")
    void hatchMorningAndIos() {
        eggRows.add(EggSketch.of(7L, SKETCH, SKETCH, LocalDateTime.of(2026, 12, 5, 23, 59)));
        assertThat(service.hatch(user, "req-morning", "morning", null, null).status()).isEqualTo("PAINTING");

        saved.clear();   // 다른 사람이 처음 깨우는 것처럼
        eggRows.add(EggSketch.of(7L, SKETCH, SKETCH, NOW.minusMinutes(1)));
        assertThat(service.hatch(user, "req-ios-001", "ios", null, null).status()).isEqualTo("PAINTING");
    }

    @Test
    @DisplayName("값을 내면: 붉은 잉크를 한 번 받고, 밑그림을 올리고, 낙서 한 장을 그리기 시작한다. 같은 요청이 다시 와도 값을 또 받지 않는다")
    void buyOnce() {
        haveOne();
        OwnDoodleViews.Item item = service.buy(user, SKETCH, "req-0001");
        assertThat(item.status()).isEqualTo("PAINTING");
        assertThat(item.painted()).isZero();
        assertThat(item.total()).isEqualTo(1);
        assertThat(item.sketch()).startsWith("https://cdn.test/public/pets/" + item.id() + "/sketch.");
        verify(points).useRedInk(user, PRICE, "own-doodle-" + item.id());
        assertThat(painter.asked).containsExactly(item.id());

        assertThat(service.buy(user, SKETCH, "req-0001").id()).isEqualTo(item.id());
        verify(points, times(1)).useRedInk(any(), anyInt(), anyString());
        assertThat(painter.asked).hasSize(1);
        assertThat(service.shelf(user)).satisfies(s -> { assertThat(s.price()).isEqualTo(PRICE); assertThat(s.open()).isTrue(); assertThat(s.doodles()).hasSize(2); });
    }

    @Test
    @DisplayName("값을 받지 않는 경우: 붉은 잉크가 모자라다 · 그릴 준비가 안 됐다 · 밑그림이 없다 · 요청 id 가 이상하다. 그때는 그림도 만들지 않는다")
    void refuse() {
        haveOne();
        redInk = 26;
        assertThatThrownBy(() -> service.buy(user, SKETCH, "req-0001")).isInstanceOf(CodedException.class).extracting("code").isEqualTo("NOT_ENOUGH_RED_INK");
        redInk = 30;
        painter.ready = false;
        assertThatThrownBy(() -> service.buy(user, SKETCH, "req-0002")).isInstanceOf(CodedException.class).extracting("code").isEqualTo("OWN_DOODLE_NOT_READY");
        assertThat(service.shelf(user).open()).isFalse();
        painter.ready = true;
        assertThatThrownBy(() -> service.buy(user, " ", "req-0003")).isInstanceOf(CodedException.class).extracting("code").isEqualTo("NO_SKETCH");
        assertThatThrownBy(() -> service.buy(user, "그림이 아닌 글", "req-0004")).isInstanceOf(CodedException.class).extracting("code").isEqualTo("NO_SKETCH");
        assertThatThrownBy(() -> service.buy(user, SKETCH, "짧")).isInstanceOf(CodedException.class).extracting("code").isEqualTo("BAD_REQUEST_ID");
        verify(points, never()).useRedInk(any(), anyInt(), anyString());
        assertThat(painter.asked).isEmpty();
        assertThat(saved).hasSize(1);
    }

    @Test
    @DisplayName("예전 끄적이: 한 장씩 남고, 아홉 장이 다 있어야 다 그린 것이다. 그리다 멈추면 값 없이 다시 그리고, 이미 그린 것은 건너뛴다")
    void paintAndRetry() {
        haveOne();
        String id = service.buy(user, SKETCH, "req-0001").id();
        legacy(saved.get(1));
        service.painted(id, "baby", "k-baby", "left");
        service.painted(id, "baby-back", "k-baby-back", null);
        assertThatThrownBy(() -> service.finished(id)).isInstanceOf(IllegalStateException.class);   // 아직 일곱 장이 없다
        service.failed(id, "그림 모델이 답하지 않아요");
        OwnDoodleViews.Item stopped = service.shelf(user).doodles().get(1);
        assertThat(stopped.status()).isEqualTo("FAILED");
        assertThat(stopped.painted()).isEqualTo(2);
        assertThat(stopped.total()).isEqualTo(9);
        assertThat(stopped.canRetry()).isTrue();
        assertThat(service.job(id)).isEmpty();   // 멈춘 것은 다시 그리라고 하기 전에는 일감이 아니다

        assertThat(service.retry(user, id).status()).isEqualTo("PAINTING");
        assertThat(painter.asked).containsExactly(id, id);
        OwnDoodleViews.Job job = service.job(id).orElseThrow();
        assertThat(job.missing()).hasSize(7).doesNotContain("baby", "baby-back");
        assertThat(job.have()).containsEntry("baby", "k-baby").hasSize(2);
        paintAll(id);
        OwnDoodleViews.Item done = service.shelf(user).doodles().get(1);
        assertThat(done.status()).isEqualTo("READY");
        assertThat(done.kind()).isEqualTo("까마귀");
        assertThat(done.looks()).hasSize(3).allSatisfy(l -> { assertThat(l.side()).isNotNull(); assertThat(l.back()).isNotNull(); assertThat(l.thumb()).isNotNull(); });
        assertThat(done.looks().get(0).facing()).isEqualTo("left");
        verify(points, times(1)).useRedInk(any(), anyInt(), anyString());   // 다시 그려도 값은 한 번
        assertThat(service.retry(user, id).status()).isEqualTo("READY");    // 다 그린 것은 다시 그리지 않는다
        assertThat(painter.asked).hasSize(2);
    }

    @Test
    @DisplayName("계속 실패하면 여섯 번째부터는 다시 그리지 않고 문의로 돌린다")
    void stuck() {
        String id = service.buy(user, SKETCH, "req-0001").id();
        for (int i = 0; i < 5; i++) { service.failed(id, "실패"); service.retry(user, id); }
        service.failed(id, "실패");
        assertThat(service.shelf(user).doodles().get(0).canRetry()).isFalse();
        assertThatThrownBy(() -> service.retry(user, id)).isInstanceOf(CodedException.class).extracting("code").isEqualTo("OWN_DOODLE_STUCK");
    }

    @Test
    @DisplayName("다시 쓰기: 낙서가 그려진 끄적이는 알에 몇 번이든 데려온다. 그려 둔 단계의 그림이 알에 적히고, 깨우는 값도 없다")
    void adoptAgain() {
        String id = service.buy(user, SKETCH, "req-0001").id();
        Tamagotchi egg = Tamagotchi.builder().name("끄적이").evolutionStage(EvolutionStage.EGG).build();
        when(pets.findActiveByUserId(7L)).thenReturn(Optional.of(egg));
        assertThatThrownBy(() -> service.adopt(user, id)).isInstanceOf(CodedException.class).extracting("code").isEqualTo("OWN_DOODLE_NOT_READY");   // 낙서도 아직
        paintAll(id);

        Tamagotchi pet = service.adopt(user, id);
        assertThat(pet.getOwnDoodleId()).isEqualTo(id);
        assertThat(pet.isReadyMade()).isTrue();
        assertThat(pet.isStarter()).isFalse();
        assertThat(pet.hatchFree()).isTrue();
        assertThat(pet.getBabyImageKey()).endsWith("/baby.abcd1234.png");
        assertThat(pet.getChildImageKey()).isNull();   // 스케치는 자랄 때 그린다
        assertThat(pet.getAdultImageKey()).isNull();
        assertThat(pet.getSketchImageKey()).contains("/sketch.");

        // 잡혀가서 새 알이 됐다: 표시는 비지만 보관함에는 그대로 있어서 값 없이 다시 데려온다
        pet.reset(LocalDateTime.of(2026, 12, 7, 9, 0));
        assertThat(pet.getOwnDoodleId()).isNull();
        assertThat(pet.getBabyImageKey()).isNull();
        assertThat(service.adopt(user, id).getOwnDoodleId()).isEqualTo(id);
        verify(points, never()).useRedInk(any(), anyInt(), anyString());

        // 알이 아니면 못 데려온다. 남의 끄적이도 못 데려온다
        Tamagotchi grown = Tamagotchi.builder().name("끄적이").evolutionStage(EvolutionStage.BABY).build();
        when(pets.findActiveByUserId(7L)).thenReturn(Optional.of(grown));
        assertThatThrownBy(() -> service.adopt(user, id)).isInstanceOf(IllegalStateException.class);
        User other = User.builder().id(8L).tossUserId("toss_8").build();
        assertThatThrownBy(() -> service.adopt(other, id)).isInstanceOf(CodedException.class).extracting("code").isEqualTo("OWN_DOODLE_NOT_FOUND");
    }

    @Test
    @DisplayName("자라면 그린다: 데려간 끄적이가 스케치가 되면 스케치 세 장을 그리기 시작하고, 옆모습이 올라오면 키우는 끄적이에도 적힌다 (잉크 모습 · 떠난 끄적이는 그대로)")
    void growsWithPet() {
        String id = service.buy(user, SKETCH, "req-0001").id();
        paintAll(id);
        Tamagotchi pet = Tamagotchi.builder().name("끄적이").evolutionStage(EvolutionStage.EGG).build();
        when(pets.findActiveByUserId(7L)).thenReturn(Optional.of(pet));
        service.adopt(user, id);
        pet.hatch();
        Tamagotchi gone = Tamagotchi.builder().name("떠난 아이").evolutionStage(EvolutionStage.CHILD).ownDoodleId(id).deadAt(NOW).build();
        when(pets.findAllByOwnDoodleIdAndStatus(id, PetStatus.ACTIVE)).thenReturn(List.of(pet, gone));

        service.grown(pet);   // 낙서: 그릴 것이 없다
        assertThat(painter.asked).containsExactly(id);

        pet.evolve(EvolutionStage.CHILD);
        service.grown(pet);
        assertThat(painter.asked).containsExactly(id, id);
        OwnDoodleViews.Item growing = service.shelf(user).doodles().get(0);
        assertThat(growing).extracting(OwnDoodleViews.Item::status, OwnDoodleViews.Item::painted, OwnDoodleViews.Item::total).containsExactly("PAINTING", 1, 4);
        service.grown(pet);   // 두 번 불러도 한 번
        assertThat(painter.asked).hasSize(2);

        paintAll(id);
        assertThat(service.shelf(user).doodles().get(0).status()).isEqualTo("READY");
        assertThat(pet.getChildImageKey()).endsWith("/child.abcd1234.png");
        assertThat(pet.getCurrentFacing()).isEqualTo("right");
        assertThat(gone.getChildImageKey()).isNull();
        verify(points, never()).useRedInk(any(), anyInt(), anyString());

        // 완성작을 잉크 모습으로 입고 있으면 그 단계 그림은 건드리지 않는다
        pet.keepInkLook("adult", "look-1", "public/looks/look-1/side.png", "left");
        pet.evolve(EvolutionStage.ADULT);
        service.grown(pet);
        paintAll(id);
        assertThat(pet.getAdultImageKey()).isEqualTo("public/looks/look-1/side.png");
        assertThat(saved.get(0).key("adult")).endsWith("/adult.abcd1234.png");
    }

    @Test
    @DisplayName("그리는 동안 자라면: 그리는 쪽이 끝냈다고 해도 남은 그림이 있으면 다 그린 것이 아니고 이어 그린다")
    void growWhilePainting() {
        String id = service.buy(user, SKETCH, "req-0001").id();
        OwnDoodleViews.Job first = service.job(id).orElseThrow();
        assertThat(first.missing()).containsExactly("baby");
        assertThat(saved.get(0).grow(1)).isFalse();   // 그리는 중이라 칸만 올린다
        service.painted(id, "baby", "k-baby", "right");
        service.finished(id);
        assertThat(saved.get(0).getStatus()).isEqualTo("PAINTING");
        assertThat(painter.asked).containsExactly(id, id);
        assertThat(service.job(id).orElseThrow().missing()).containsExactly("child", "child-back", "child-thumb");
        paintAll(id);
        assertThat(saved.get(0).isReady()).isTrue();
    }

    @Test
    @DisplayName("결제 전 읽어 보기: 무엇으로 읽었는지 알려 주고 값도 그림도 없다. 하루 서른 번까지. 고친 이름으로 사면 그 이름이 일감에 실린다")
    void readThenBuyWithKind() {
        assertThat(service.read(user, SKETCH).kind()).isEqualTo("거북이");
        verify(points, never()).useRedInk(any(), anyInt(), anyString());
        assertThat(painter.asked).isEmpty();
        assertThat(saved).isEmpty();
        assertThatThrownBy(() -> service.read(user, " ")).isInstanceOf(CodedException.class).extracting("code").isEqualTo("NO_SKETCH");
        for (int i = 1; i < OwnDoodleService.READS_PER_DAY; i++) service.read(user, SKETCH);
        assertThatThrownBy(() -> service.read(user, SKETCH)).isInstanceOf(CodedException.class).extracting("code").isEqualTo("OWN_DOODLE_READ_LIMIT");
        assertThat(painter.reads).isEqualTo(OwnDoodleService.READS_PER_DAY);

        // 거북이가 아니라 강아지라고 고쳐서 산다
        OwnDoodleViews.Item item = service.buy(user, SKETCH, "req-0001", null, " 강아지 ");
        assertThat(item.kind()).isEqualTo("강아지");
        assertThat(service.job(item.id()).orElseThrow().kind()).isEqualTo("강아지");
        assertThatThrownBy(() -> service.buy(user, SKETCH, "req-0002", null, "가".repeat(21))).isInstanceOf(CodedException.class).extracting("code").isEqualTo("BAD_KIND");
        // 이름 없이 사면 그릴 때 정한다
        assertThat(service.job(service.buy(user, SKETCH, "req-0003").id()).orElseThrow().kind()).isNull();
    }

    @Test
    @DisplayName("지금 데려오기: 키우는 끄적이가 알이 아니어도, 헤어지고(새 알로) 바로 데려온다. 그냥 데려오기는 알일 때만")
    void adoptReplacing() {
        String id = service.buy(user, SKETCH, "req-0001").id();
        paintAll(id);
        Tamagotchi grown = Tamagotchi.builder().name("끄적이").evolutionStage(EvolutionStage.CHILD).starterId("rabbit").build();
        when(pets.findActiveByUserId(7L)).thenReturn(Optional.of(grown));
        assertThatThrownBy(() -> service.adopt(user, id)).isInstanceOf(IllegalStateException.class);
        List<User> restarted = new ArrayList<>();
        service.useRestarter(u -> { restarted.add(u); grown.reset(LocalDateTime.of(2026, 12, 7, 9, 0)); return grown; });
        Tamagotchi pet = service.adopt(user, id, true);
        assertThat(restarted).containsExactly(user);
        assertThat(pet.getEvolutionStage()).isEqualTo(EvolutionStage.EGG);
        assertThat(pet.getOwnDoodleId()).isEqualTo(id);
        assertThat(pet.isStarter()).isFalse();
        // 스타팅을 키우다 바꿔 데려온 알도 그냥 깨운다 (첫 알이 아니어도 붉은 잉크가 들지 않는다)
        assertThat(pet.hatchFree()).isTrue();
        assertThat(pet.hatchFree(LocalDateTime.of(2026, 12, 7, 9, 1))).isTrue();
        // 이미 알이면 새로 돌리지 않는다
        service.adopt(user, id, true);
        assertThat(restarted).hasSize(1);
    }

    @Test
    @DisplayName("데려올 때 넣을 그림: 그려 둔 단계의 옆모습만 그림째로 준다. 낙서도 없으면 · 남의 것 · 못 받아 온 그림은 거절")
    void sides() {
        String id = service.buy(user, SKETCH, "req-0001").id();
        assertThatThrownBy(() -> service.sides(user, id)).isInstanceOf(CodedException.class).extracting("code").isEqualTo("OWN_DOODLE_NOT_READY");
        paintAll(id);
        assertThatThrownBy(() -> service.sides(user, id)).isInstanceOf(CodedException.class).extracting("code").isEqualTo("OWN_DOODLE_IMAGE_MISSING");   // 받아 오는 길이 없다
        service.useFetcher(key -> key.getBytes());
        assertThat(service.sides(user, id).keySet()).containsExactly("BABY");
        saved.get(0).grow(2);
        paintAll(id);
        java.util.Map<String, String> sides = service.sides(user, id);
        assertThat(sides.keySet()).containsExactly("BABY", "CHILD", "ADULT");
        assertThat(sides.get("CHILD")).startsWith("data:image/png;base64,");
        assertThat(new String(java.util.Base64.getDecoder().decode(sides.get("ADULT").substring("data:image/png;base64,".length())))).endsWith("/adult.abcd1234.png");
        User other = User.builder().id(8L).tossUserId("toss_8").build();
        assertThatThrownBy(() -> service.sides(other, id)).isInstanceOf(CodedException.class).extracting("code").isEqualTo("OWN_DOODLE_NOT_FOUND");
    }

    @Test
    @DisplayName("그림 저장 자리: 뒷모습 · 큰 그림도 끄적이 폴더 아래에 단계 이름으로 놓인다")
    void keys() {
        PetImage png = PetImage.fromBase64(SKETCH);
        String id = "0123456789abcdef0123456789abcdef";
        assertThat(PetImage.key(id, "child-back", png)).startsWith("public/pets/" + id + "/child-back.").endsWith(".png");
        assertThat(PetImage.key(id, "adult-thumb", png)).startsWith("public/pets/" + id + "/adult-thumb.");
        assertThatThrownBy(() -> PetImage.key(id, "sketch-back", png)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PetImage.key(id, "egg", png)).isInstanceOf(IllegalArgumentException.class);
    }

    private static final class FakeStore implements PetImageStore {
        @Override public boolean enabled() { return true; }
        @Override public String put(String publicId, String stage, PetImage image) { return PetImage.key(publicId, stage, image); }
        @Override public Optional<String> url(String key) { return Optional.ofNullable(key).map(k -> "https://cdn.test/" + k); }
    }

    private static final class FakePainter implements OwnDoodlePainter {
        boolean ready = true;
        final List<String> asked = new ArrayList<>();
        @Override public boolean ready() { return ready; }
        @Override public void paint(String doodlePublicId) { asked.add(doodlePublicId); }
        @Override public String read(PetImage sketch) { reads++; return "거북이"; }
        int reads;
    }
}
