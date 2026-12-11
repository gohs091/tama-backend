package com.tamagochi.tamagochi.service.owndoodle;

import com.tamagochi.tamagochi.domain.owndoodle.OwnDoodle;
import com.tamagochi.tamagochi.domain.point.PointWallet;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.owndoodle.OwnDoodleRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.point.PointService;
import com.tamagochi.tamagochi.service.storage.PetImage;
import com.tamagochi.tamagochi.service.storage.PetImageStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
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
 * 스프링 문맥 없이 돈다 (테스트 문맥 수의 한계 때문에: build.gradle.kts 의 설명). 저장소 · 지갑 · 그리는 일은 가짜다.
 */
class OwnDoodleServiceTest {

    /** 1x1 PNG */
    private static final String SKETCH = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==";
    private static final int PRICE = 27;

    private final OwnDoodleRepository doodles = mock(OwnDoodleRepository.class);
    private final TamagotchiRepository pets = mock(TamagotchiRepository.class);
    private final PointService points = mock(PointService.class);
    private final FakeStore store = new FakeStore();
    private final FakePainter painter = new FakePainter();
    private final List<OwnDoodle> saved = new ArrayList<>();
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
        when(points.getWallet(user)).thenAnswer(inv -> PointWallet.builder().redInk(redInk).build());
    }

    /** 그리는 일이 한 것처럼: 없는 그림을 다 올리고 끝났다고 알린다 */
    private void paintAll(String id) {
        OwnDoodleViews.Job job = service.job(id).orElseThrow();
        for (String slot : job.missing()) service.painted(id, slot, "public/pets/" + id + "/" + slot + ".abcd1234.png", OwnDoodle.STAGES.contains(slot) ? "right" : null);
        service.named(id, "까마귀");
        service.finished(id);
    }

    @Test
    @DisplayName("이야기 1부(사장을 이기기 전): 그릴 수 없다 (STORY_LOCKED · 값을 받지 않는다). 사장을 이긴 뒤 첫 한 마리는 값 없이 그린다 (붉은 잉크가 없어도)")
    void storyGate() {
        com.tamagochi.tamagochi.service.invasion.StoryProgress story = mock(com.tamagochi.tamagochi.service.invasion.StoryProgress.class);
        service.useStory(story);
        when(story.opened(7L)).thenReturn(false);
        assertThat(service.shelf(user).locked()).isTrue();
        assertThatThrownBy(() -> service.buy(user, SKETCH, "req-lock1")).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "STORY_LOCKED");
        assertThat(saved).isEmpty();

        when(story.opened(7L)).thenReturn(true);
        when(story.freeDraw(7L)).thenReturn(true);
        redInk = 0;
        assertThat(service.shelf(user)).satisfies(s -> { assertThat(s.locked()).isFalse(); assertThat(s.price()).isZero(); });
        OwnDoodleViews.Item item = service.buy(user, SKETCH, "req-free1");
        assertThat(item.status()).isEqualTo("PAINTING");
        assertThat(saved.get(0).getPaidRedInk()).isZero();
        verify(points, never()).useRedInk(any(), anyInt(), anyString());

        // 두 번째부터는 다시 값이 있다
        when(story.freeDraw(7L)).thenReturn(false);
        assertThat(service.shelf(user).price()).isEqualTo(PRICE);
        assertThatThrownBy(() -> service.buy(user, SKETCH, "req-paid2")).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "NOT_ENOUGH_RED_INK");
    }

    @Test
    @DisplayName("첫날 그린 알 속 밑그림: 맡기면 되찾을 수 있고(다시 맡기면 바뀐다), 이상한 그림은 거절, 숨을 불어넣으면(사면) 지운다")
    void eggSketch() {
        com.tamagochi.tamagochi.repository.owndoodle.EggSketchRepository eggs = mock(com.tamagochi.tamagochi.repository.owndoodle.EggSketchRepository.class);
        List<com.tamagochi.tamagochi.domain.owndoodle.EggSketch> rows = new ArrayList<>();
        when(eggs.findByUserId(7L)).thenAnswer(inv -> rows.stream().findFirst());
        when(eggs.save(any(com.tamagochi.tamagochi.domain.owndoodle.EggSketch.class))).thenAnswer(inv -> { rows.add(inv.getArgument(0)); return inv.getArgument(0); });
        service.useEggs(eggs);
        assertThat(service.egg(user)).isNull();
        service.keepEgg(user, SKETCH, SKETCH);
        assertThat(service.egg(user)).isEqualTo(new OwnDoodleViews.Egg(SKETCH, SKETCH));
        String other = SKETCH.replace("png", "jpeg");
        service.keepEgg(user, other, SKETCH);
        assertThat(rows).hasSize(1);
        assertThat(service.egg(user).sketch()).isEqualTo(other);
        assertThatThrownBy(() -> service.keepEgg(user, "hello", SKETCH)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "NO_SKETCH");
        assertThatThrownBy(() -> service.keepEgg(user, SKETCH, null)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "NO_SKETCH");
        service.buy(user, SKETCH, "req-egg-1");
        verify(eggs).deleteByUserId(7L);
    }

    @Test
    @DisplayName("값을 내면: 붉은 잉크를 한 번 받고, 밑그림을 올리고, 그리기를 시작한다. 같은 요청이 다시 와도 값을 또 받지 않는다")
    void buyOnce() {
        OwnDoodleViews.Item item = service.buy(user, SKETCH, "req-0001");
        assertThat(item.status()).isEqualTo("PAINTING");
        assertThat(item.painted()).isZero();
        assertThat(item.total()).isEqualTo(9);
        assertThat(item.sketch()).startsWith("https://cdn.test/public/pets/" + item.id() + "/sketch.");
        verify(points).useRedInk(user, PRICE, "own-doodle-" + item.id());
        assertThat(painter.asked).containsExactly(item.id());

        assertThat(service.buy(user, SKETCH, "req-0001").id()).isEqualTo(item.id());
        verify(points, times(1)).useRedInk(any(), anyInt(), anyString());
        assertThat(painter.asked).hasSize(1);
        assertThat(service.shelf(user)).satisfies(s -> { assertThat(s.price()).isEqualTo(PRICE); assertThat(s.open()).isTrue(); assertThat(s.doodles()).hasSize(1); });
    }

    @Test
    @DisplayName("값을 받지 않는 경우: 붉은 잉크가 모자라다 · 그릴 준비가 안 됐다 · 밑그림이 없다 · 요청 id 가 이상하다. 그때는 그림도 만들지 않는다")
    void refuse() {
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
        assertThat(saved).isEmpty();
    }

    @Test
    @DisplayName("그리기: 한 장씩 남고, 아홉 장이 다 있어야 다 그린 것이다. 그리다 멈추면 값 없이 다시 그리고, 이미 그린 것은 건너뛴다")
    void paintAndRetry() {
        String id = service.buy(user, SKETCH, "req-0001").id();
        service.painted(id, "baby", "k-baby", "left");
        service.painted(id, "baby-back", "k-baby-back", null);
        assertThatThrownBy(() -> service.finished(id)).isInstanceOf(IllegalStateException.class);   // 아직 일곱 장이 없다
        service.failed(id, "그림 모델이 답하지 않아요");
        OwnDoodleViews.Item stopped = service.shelf(user).doodles().get(0);
        assertThat(stopped.status()).isEqualTo("FAILED");
        assertThat(stopped.painted()).isEqualTo(2);
        assertThat(stopped.canRetry()).isTrue();
        assertThat(service.job(id)).isEmpty();   // 멈춘 것은 다시 그리라고 하기 전에는 일감이 아니다

        assertThat(service.retry(user, id).status()).isEqualTo("PAINTING");
        assertThat(painter.asked).containsExactly(id, id);
        OwnDoodleViews.Job job = service.job(id).orElseThrow();
        assertThat(job.missing()).hasSize(7).doesNotContain("baby", "baby-back");
        assertThat(job.have()).containsEntry("baby", "k-baby");
        paintAll(id);
        OwnDoodleViews.Item done = service.shelf(user).doodles().get(0);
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
    @DisplayName("다시 쓰기: 다 그린 끄적이는 알에 몇 번이든 데려온다. 세 단계의 그림이 알에 적혀 자랄 때 그릴 것이 없고, 깨우는 값도 없다")
    void adoptAgain() {
        String id = service.buy(user, SKETCH, "req-0001").id();
        Tamagotchi egg = Tamagotchi.builder().name("끄적이").evolutionStage(EvolutionStage.EGG).build();
        when(pets.findActiveByUserId(7L)).thenReturn(Optional.of(egg));
        assertThatThrownBy(() -> service.adopt(user, id)).isInstanceOf(CodedException.class).extracting("code").isEqualTo("OWN_DOODLE_NOT_READY");   // 그리는 중
        paintAll(id);

        Tamagotchi pet = service.adopt(user, id);
        assertThat(pet.getOwnDoodleId()).isEqualTo(id);
        assertThat(pet.isReadyMade()).isTrue();
        assertThat(pet.isStarter()).isFalse();
        assertThat(pet.hatchFree()).isTrue();
        assertThat(pet.getBabyImageKey()).endsWith("/baby.abcd1234.png");
        assertThat(pet.getChildImageKey()).endsWith("/child.abcd1234.png");
        assertThat(pet.getAdultImageKey()).endsWith("/adult.abcd1234.png");
        assertThat(pet.getSketchImageKey()).contains("/sketch.");

        // 잡혀가서 새 알이 됐다: 표시는 비지만 보관함에는 그대로 있어서 값 없이 다시 데려온다
        pet.reset(java.time.LocalDateTime.of(2026, 12, 7, 9, 0));
        assertThat(pet.getOwnDoodleId()).isNull();
        assertThat(pet.getBabyImageKey()).isNull();
        assertThat(service.adopt(user, id).getOwnDoodleId()).isEqualTo(id);
        verify(points, times(1)).useRedInk(any(), anyInt(), anyString());

        // 알이 아니면 못 데려온다. 남의 끄적이도 못 데려온다
        Tamagotchi grown = Tamagotchi.builder().name("끄적이").evolutionStage(EvolutionStage.BABY).build();
        when(pets.findActiveByUserId(7L)).thenReturn(Optional.of(grown));
        assertThatThrownBy(() -> service.adopt(user, id)).isInstanceOf(IllegalStateException.class);
        User other = User.builder().id(8L).tossUserId("toss_8").build();
        assertThatThrownBy(() -> service.adopt(other, id)).isInstanceOf(CodedException.class).extracting("code").isEqualTo("OWN_DOODLE_NOT_FOUND");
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
        service.useRestarter(u -> { restarted.add(u); grown.reset(java.time.LocalDateTime.of(2026, 12, 7, 9, 0)); return grown; });
        Tamagotchi pet = service.adopt(user, id, true);
        assertThat(restarted).containsExactly(user);
        assertThat(pet.getEvolutionStage()).isEqualTo(EvolutionStage.EGG);
        assertThat(pet.getOwnDoodleId()).isEqualTo(id);
        assertThat(pet.isStarter()).isFalse();
        // 이미 알이면 새로 돌리지 않는다
        service.adopt(user, id, true);
        assertThat(restarted).hasSize(1);
    }

    @Test
    @DisplayName("데려올 때 넣을 그림: 다 그린 끄적이의 세 단계 옆모습을 그림째로 준다. 그리는 중 · 남의 것 · 못 받아 온 그림은 거절")
    void sides() {
        String id = service.buy(user, SKETCH, "req-0001").id();
        assertThatThrownBy(() -> service.sides(user, id)).isInstanceOf(CodedException.class).extracting("code").isEqualTo("OWN_DOODLE_NOT_READY");
        paintAll(id);
        assertThatThrownBy(() -> service.sides(user, id)).isInstanceOf(CodedException.class).extracting("code").isEqualTo("OWN_DOODLE_IMAGE_MISSING");   // 받아 오는 길이 없다
        service.useFetcher(key -> key.getBytes());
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
