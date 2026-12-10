package com.tamagochi.tamagochi.service.inklook;

import com.tamagochi.tamagochi.domain.inklook.InkLook;
import com.tamagochi.tamagochi.domain.owndoodle.OwnDoodle;
import com.tamagochi.tamagochi.domain.point.PointWallet;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.StarterCatalog;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.inklook.InkLookRepository;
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
 * 잉크를 발라 진화하기: 값을 그리기 전에 한 번만 받고, 그린 모습을 저장해 두었다가 같은 끄적이 · 같은 잉크면 값 없이 다시 입는다.
 * 스프링 문맥 없이 돈다 (테스트 문맥 수의 한계 때문에: build.gradle.kts 의 설명). 저장소 · 지갑 · 그리는 일은 가짜다.
 */
class InkLookServiceTest {

    private static final int PRICE = 5;
    private static final String LAVA = "lava", PHOENIX = "phoenix";

    private final InkLookRepository looks = mock(InkLookRepository.class);
    private final TamagotchiRepository pets = mock(TamagotchiRepository.class);
    private final OwnDoodleRepository doodles = mock(OwnDoodleRepository.class);
    private final PointService points = mock(PointService.class);
    private final FakePainter painter = new FakePainter();
    private final List<InkLook> saved = new ArrayList<>();
    private final User user = User.builder().id(7L).tossUserId("toss_7").build();
    private InkLookService service;
    private Tamagotchi pet;
    private int redInk = 30;

    @BeforeEach
    void setUp() {
        service = new InkLookService(looks, pets, doodles, points, new FakeStore(), painter, Clock.fixed(Instant.parse("2026-12-07T03:00:00Z"), ZoneId.of("Asia/Seoul")), PRICE);
        when(looks.save(any(InkLook.class))).thenAnswer(inv -> { saved.add(inv.getArgument(0)); return inv.getArgument(0); });
        when(looks.findByPublicId(anyString())).thenAnswer(inv -> saved.stream().filter(l -> l.getPublicId().equals(inv.getArgument(0))).findFirst());
        when(looks.findByUserIdAndOwnerKeyAndStageAndInkId(any(), anyString(), anyString(), anyString())).thenAnswer(inv -> saved.stream()
                .filter(l -> l.getUserId().equals(inv.getArgument(0)) && l.getOwnerKey().equals(inv.getArgument(1)) && l.getStage().equals(inv.getArgument(2)) && l.getInkId().equals(inv.getArgument(3))).findFirst());
        when(points.getWallet(user)).thenAnswer(inv -> PointWallet.builder().redInk(redInk).build());
        when(pets.findActiveByUserId(7L)).thenAnswer(inv -> Optional.ofNullable(pet));
        pet = starter("rabbit", EvolutionStage.BABY);
    }

    private Tamagotchi starter(String id, EvolutionStage stage) {
        return Tamagotchi.builder().user(user).name("끄적이").evolutionStage(stage).starterId(id).faction("nature-spirits").hunger(50).strength(50).build();
    }

    /** 그리는 일이 한 것처럼: 없는 그림을 다 올리고 끝났다고 알린다 */
    private void paintAll(String id) {
        InkLookViews.Job job = service.job(id).orElseThrow();
        for (String slot : job.missing()) service.painted(id, slot, "public/pets/" + id + "/" + job.stage() + ("side".equals(slot) ? "" : "-" + slot) + ".abcd1234.png", "side".equals(slot) ? "left" : null);
        service.finished(id);
    }

    @Test
    @DisplayName("값을 내면: 붉은 잉크를 한 번 받고 그리기를 시작한다. 그리는 중에 다시 눌러도 값을 또 받지 않는다. 다 그리면 다음 진화에 그 모습을 입는다")
    void buyPaintWear() {
        assertThat(service.offer(user)).extracting(InkLookViews.Offer::stage, InkLookViews.Offer::inkId, InkLookViews.Offer::look).containsExactly("child", null, null);
        pet.setInkLoadout(LAVA, null, null);
        InkLookViews.Look l = service.buy(user);
        assertThat(l).extracting(InkLookViews.Look::stage, InkLookViews.Look::inkId, InkLookViews.Look::status, InkLookViews.Look::painted, InkLookViews.Look::total)
                .containsExactly("child", LAVA, "PAINTING", 0, 3);
        verify(points, times(1)).useRedInk(user, PRICE, "ink-look-" + l.id());
        assertThat(painter.asked).containsExactly(l.id());
        assertThat(service.buy(user).id()).isEqualTo(l.id());   // 그리는 중에 다시 눌렀다
        verify(points, times(1)).useRedInk(eq(user), anyInt(), anyString());
        assertThat(painter.asked).hasSize(1);
        assertThat(service.offer(user).chosen()).isFalse();
        assertThatThrownBy(() -> service.image(user, l.id())).isInstanceOf(CodedException.class).extracting("code").isEqualTo("INK_LOOK_NOT_READY");

        paintAll(l.id());
        InkLookViews.Offer ready = service.offer(user);
        assertThat(ready.chosen()).isTrue();
        assertThat(ready.look()).extracting(InkLookViews.Look::status, InkLookViews.Look::painted, InkLookViews.Look::facing).containsExactly("READY", 3, "left");
        assertThat(ready.look().side()).startsWith("https://cdn.test/public/pets/" + l.id() + "/child.");
        assertThat(ready.look().back()).contains("/child-back.");
        assertThat(ready.wearing()).isEmpty();   // 아직 진화하지 않았다

        pet.evolve(EvolutionStage.CHILD);
        assertThat(pet.lookId("child")).isEqualTo(l.id());
        assertThat(pet.stageImageKey("child")).isEqualTo(saved.get(0).getSideKey());
        assertThat(pet.getCurrentFacing()).isEqualTo("left");
        assertThat(pet.getPendingLookId()).isNull();
        InkLookViews.Offer after = service.offer(user);
        assertThat(after.wearing()).containsOnlyKeys("child");
        assertThat(after.wearing().get("child").thumb()).contains("/child-thumb.");
        assertThat(after).extracting(InkLookViews.Offer::stage, InkLookViews.Offer::inkId).containsExactly("adult", null);   // 잉크 칸은 진화하며 비었다

        service.useFetcher(key -> key.getBytes());
        assertThat(service.image(user, l.id())).containsEntry("stage", "CHILD").containsEntry("facing", "left");
        assertThat(service.image(user, l.id()).get("image")).startsWith("data:image/png;base64,");
    }

    @Test
    @DisplayName("같은 끄적이 · 같은 단계 · 같은 잉크면 새로 그리지 않고 값 없이 그대로 입는다. 다른 잉크 · 다른 끄적이는 따로 값을 낸다")
    void reuseWithoutPaying() {
        pet.setInkLoadout(LAVA, null, null);
        String first = service.buy(user).id();
        paintAll(first);

        // 잡혀간 뒤 같은 토끼로 다시 시작해 같은 잉크를 넣었다
        pet = starter("rabbit", EvolutionStage.BABY);
        pet.setInkLoadout(LAVA, null, null);
        assertThat(service.offer(user)).extracting(o -> o.look().status(), InkLookViews.Offer::chosen).containsExactly("READY", false);
        assertThat(service.buy(user).id()).isEqualTo(first);
        verify(points, times(1)).useRedInk(eq(user), anyInt(), anyString());
        assertThat(painter.asked).hasSize(1);
        assertThat(pet.getPendingLookId()).isEqualTo(first);
        assertThat(service.offer(user).chosen()).isTrue();

        // 다른 잉크는 다른 모습이다
        pet.setInkLoadout(PHOENIX, null, null);
        assertThat(service.offer(user).look()).isNull();
        String second = service.buy(user).id();
        assertThat(second).isNotEqualTo(first);
        verify(points, times(2)).useRedInk(eq(user), anyInt(), anyString());

        // 다른 끄적이(호랑이)에 같은 잉크도 다른 모습이다
        pet = starter("tiger", EvolutionStage.BABY);
        pet.setInkLoadout(LAVA, null, null);
        assertThat(service.buy(user).id()).isNotIn(first, second);
        verify(points, times(3)).useRedInk(eq(user), anyInt(), anyString());
    }

    @Test
    @DisplayName("그대로 자라기: 고른 잉크 모습을 내려놓으면 원래 모습으로 진화한다. 그려 둔 모습은 남아 다음에 값 없이 다시 고른다")
    void plain() {
        pet.setInkLoadout(LAVA, null, null);
        String id = service.buy(user).id();
        paintAll(id);
        assertThat(pet.getPendingLookId()).isEqualTo(id);
        assertThat(service.plain(user).chosen()).isFalse();
        assertThat(pet.getPendingLookId()).isNull();
        assertThat(pet.getPendingImageKey()).isNull();
        assertThat(service.buy(user).id()).isEqualTo(id);   // 마음을 바꿔 다시 골랐다: 값은 그대로 한 번
        verify(points, times(1)).useRedInk(eq(user), anyInt(), anyString());
        service.plain(user);
        pet.evolve(EvolutionStage.CHILD);
        assertThat(pet.lookId("child")).isNull();
        assertThat(pet.stageImageKey("child")).isNull();
        assertThat(service.offer(user).wearing()).isEmpty();
    }

    @Test
    @DisplayName("그리는 동안 잉크를 바꿨거나 끄적이가 바뀌었으면 입히지 않고 보관만 한다")
    void finishedForSomeoneElse() {
        pet.setInkLoadout(LAVA, null, null);
        String id = service.buy(user).id();
        pet.setInkLoadout(PHOENIX, null, null);
        paintAll(id);
        assertThat(pet.getPendingLookId()).isNull();
        assertThat(saved.get(0).isReady()).isTrue();

        pet.setInkLoadout(LAVA, null, null);
        String tigerLook;
        pet = starter("tiger", EvolutionStage.BABY);
        pet.setInkLoadout(LAVA, null, null);
        tigerLook = service.buy(user).id();
        pet = starter("rabbit", EvolutionStage.BABY);   // 그리는 동안 다른 끄적이가 됐다
        pet.setInkLoadout(LAVA, null, null);
        paintAll(tigerLook);
        assertThat(pet.getPendingLookId()).isNull();
    }

    @Test
    @DisplayName("그릴 때 볼 것: 스타팅은 서버에 든 그림, 나만의 끄적이는 보관함의 밑그림과 앞 단계 그림. 스케치를 잉크 모습으로 입었으면 완성작은 그 모습에서 자란다")
    void whatThePainterSees() {
        pet.setInkLoadout(LAVA, null, null);
        String child = service.buy(user).id();
        assertThat(service.job(child).orElseThrow()).extracting(InkLookViews.Job::originRef, InkLookViews.Job::baseRef, InkLookViews.Job::kind, InkLookViews.Job::faction)
                .containsExactly("res:starters/rabbit/baby.png", "res:starters/rabbit/baby.png", "토끼", "nature-spirits");
        paintAll(child);
        pet.evolve(EvolutionStage.CHILD);
        pet.setInkLoadout(PHOENIX, null, null);
        String adult = service.buy(user).id();
        assertThat(service.job(adult).orElseThrow()).extracting(InkLookViews.Job::stage, InkLookViews.Job::originRef, InkLookViews.Job::baseRef)
                .containsExactly("adult", "res:starters/rabbit/baby.png", saved.get(0).getSideKey());

        // 잉크 없이 자란 스케치의 완성작은 원래 스케치에서
        pet = starter("tiger", EvolutionStage.CHILD);
        pet.setInkLoadout(LAVA, null, null);
        assertThat(service.job(service.buy(user).id()).orElseThrow().baseRef()).isEqualTo("res:starters/tiger/child.png");

        // 나만의 끄적이
        OwnDoodle d = OwnDoodle.bought(7L, "req-00000001", "sky", "강아지", 27, LocalDateTime.now());
        d.keepSketch("public/pets/" + d.getPublicId() + "/sketch.aaaa1111.jpg", null);
        for (String slot : OwnDoodle.SLOTS) d.keep(slot, "public/pets/" + d.getPublicId() + "/" + slot + ".abcd1234.png");
        d.ready(LocalDateTime.now());
        when(doodles.findByPublicId(d.getPublicId())).thenReturn(Optional.of(d));
        pet = Tamagotchi.builder().user(user).name("끄적이").evolutionStage(EvolutionStage.EGG).hunger(50).strength(50).build();
        pet.adoptOwnDoodle(d);
        pet.hatch();
        pet.setInkLoadout(LAVA, null, null);
        String own = service.buy(user).id();
        assertThat(saved.get(saved.size() - 1).getOwnerKey()).isEqualTo("own:" + d.getPublicId());
        assertThat(service.job(own).orElseThrow()).extracting(InkLookViews.Job::originRef, InkLookViews.Job::baseRef, InkLookViews.Job::kind)
                .containsExactly(d.getSketchKey(), d.key("baby"), "강아지");
        paintAll(own);
        pet.evolve(EvolutionStage.CHILD);
        assertThat(pet.stageImageKey("child")).isEqualTo(saved.get(saved.size() - 1).getSideKey());   // 보관함의 원래 스케치 대신 잉크 모습
        assertThat(d.key("child")).endsWith("/child.abcd1234.png");                                   // 보관함의 그림은 그대로다
    }

    @Test
    @DisplayName("값을 받지 않는 때: 붉은 잉크가 모자라다 · 넣은 잉크가 없다 · 그릴 준비가 안 됐다 · 바를 수 없는 끄적이(그려 키우던 끄적이 · 알 · 완성작 · 없음)")
    void refusals() {
        assertThatThrownBy(() -> service.buy(user)).isInstanceOf(CodedException.class).extracting("code").isEqualTo("INK_LOOK_NO_INK");
        pet.setInkLoadout(LAVA, null, null);
        redInk = PRICE - 1;
        assertThatThrownBy(() -> service.buy(user)).isInstanceOf(CodedException.class).extracting("code").isEqualTo("NOT_ENOUGH_RED_INK");
        redInk = 30;
        painter.ready = false;
        assertThat(service.offer(user).open()).isFalse();
        assertThatThrownBy(() -> service.buy(user)).isInstanceOf(CodedException.class).extracting("code").isEqualTo("INK_LOOK_NOT_READY");
        painter.ready = true;

        for (Tamagotchi other : List.of(starter(null, EvolutionStage.BABY), starter("rabbit", EvolutionStage.EGG), starter("rabbit", EvolutionStage.ADULT))) {
            pet = other;
            pet.setInkLoadout(LAVA, null, null);
            assertThat(service.offer(user).stage()).isNull();
            assertThatThrownBy(() -> service.buy(user)).isInstanceOf(CodedException.class).extracting("code").isEqualTo("INK_LOOK_NOT_NOW");
        }
        pet = null;
        assertThat(service.offer(user).stage()).isNull();
        assertThatThrownBy(() -> service.buy(user)).isInstanceOf(CodedException.class).extracting("code").isEqualTo("INK_LOOK_NOT_NOW");

        assertThat(saved).isEmpty();
        assertThat(painter.asked).isEmpty();
        verify(points, never()).useRedInk(any(), anyInt(), anyString());
    }

    @Test
    @DisplayName("이야기 1부(사장을 이기기 전): 스타팅은 잉크를 바를 자리가 없고(묻지 않고 자란다) 사도 STORY_LOCKED. 나만의 끄적이는 막지 않는다. 2부면 스타팅도 바른다")
    void storyGate() {
        com.tamagochi.tamagochi.service.invasion.StoryProgress story = mock(com.tamagochi.tamagochi.service.invasion.StoryProgress.class);
        service.useStory(story);
        when(story.opened(7L)).thenReturn(false);
        pet.setInkLoadout(LAVA, null, null);
        assertThat(service.offer(user).stage()).isNull();
        assertThatThrownBy(() -> service.buy(user)).isInstanceOf(CodedException.class).extracting("code").isEqualTo("STORY_LOCKED");
        verify(points, never()).useRedInk(any(), anyInt(), anyString());

        when(story.opened(7L)).thenReturn(true);
        assertThat(service.offer(user).stage()).isEqualTo("child");
        assertThat(service.buy(user).status()).isEqualTo("PAINTING");
    }

    @Test
    @DisplayName("그리다 멈추면 값 없이 다시 그린다 (그린 데까지는 남는다). 남의 모습은 건드리지 못한다")
    void retry() {
        pet.setInkLoadout(LAVA, null, null);
        String id = service.buy(user).id();
        service.painted(id, "side", "public/pets/" + id + "/child.abcd1234.png", "right");
        service.failed(id, "그림 모델이 대답하지 않았어요");
        assertThat(service.offer(user).look()).extracting(InkLookViews.Look::status, InkLookViews.Look::painted, InkLookViews.Look::canRetry).containsExactly("FAILED", 1, true);
        assertThat(service.buy(user).status()).isEqualTo("FAILED");   // 다시 눌러도 값을 또 받지 않고, 저절로 다시 그리지도 않는다
        assertThat(service.retry(user, id).status()).isEqualTo("PAINTING");
        assertThat(painter.asked).containsExactly(id, id);
        assertThat(service.job(id).orElseThrow()).extracting(InkLookViews.Job::missing, InkLookViews.Job::sideKey).containsExactly(List.of("back", "thumb"), "public/pets/" + id + "/child.abcd1234.png");
        verify(points, times(1)).useRedInk(eq(user), anyInt(), anyString());

        User other = User.builder().id(8L).tossUserId("toss_8").build();
        assertThatThrownBy(() -> service.retry(other, id)).isInstanceOf(CodedException.class).extracting("code").isEqualTo("INK_LOOK_NOT_FOUND");
        assertThatThrownBy(() -> service.image(other, id)).isInstanceOf(CodedException.class).extracting("code").isEqualTo("INK_LOOK_NOT_FOUND");

        for (int i = 2; i < InkLookService.MAX_ATTEMPTS; i++) { service.failed(id, "또"); service.retry(user, id); }
        service.failed(id, "또");
        assertThat(service.offer(user).look().canRetry()).isFalse();
        assertThatThrownBy(() -> service.retry(user, id)).isInstanceOf(CodedException.class).extracting("code").isEqualTo("INK_LOOK_STUCK");
    }

    @Test
    @DisplayName("스타팅마다 서버에 낙서 · 스케치 그림이 들어 있다 (잉크 모습을 그릴 때 본다). 스타팅을 더하면 그림도 넣어야 한다")
    void starterArtOnServer() {
        for (StarterCatalog.Starter s : StarterCatalog.all()) {
            for (String stage : List.of("baby", "child")) {
                String ref = InkLookService.starterRef(s.id(), stage);
                assertThat(ImageInkLookPainter.resource(ref.substring(InkLookService.RES.length()))).as(ref).hasSizeGreaterThan(500);
            }
        }
    }

    private static final class FakeStore implements PetImageStore {
        @Override public boolean enabled() { return true; }
        @Override public String put(String publicId, String stage, PetImage image) { return PetImage.key(publicId, stage, image); }
        @Override public Optional<String> url(String key) { return Optional.ofNullable(key).map(k -> "https://cdn.test/" + k); }
    }

    private static final class FakePainter implements InkLookPainter {
        boolean ready = true;
        final List<String> asked = new ArrayList<>();
        @Override public boolean ready() { return ready; }
        @Override public void paint(String lookPublicId) { asked.add(lookPublicId); }
    }
}
