package com.tamagochi.tamagochi.service.inklook;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamagochi.tamagochi.domain.inklook.InkLook;
import com.tamagochi.tamagochi.domain.point.PointWallet;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.inklook.InkLookRepository;
import com.tamagochi.tamagochi.repository.owndoodle.OwnDoodleRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.character.DoodleSubjectService;
import com.tamagochi.tamagochi.service.character.FinalDesignService;
import com.tamagochi.tamagochi.service.character.ImageGenerationService;
import com.tamagochi.tamagochi.service.character.SketchDesignService;
import com.tamagochi.tamagochi.service.point.PointService;
import com.tamagochi.tamagochi.service.storage.PetImage;
import com.tamagochi.tamagochi.service.storage.PetImageFetcher;
import com.tamagochi.tamagochi.service.storage.PetImageStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.notNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 잉크를 바른 모습을 그리는 일: 옆모습(잉크 설명을 넣어) → 뒷모습 · 큰 그림, 그리다 멈췄을 때 이어 그리기.
 * 그림 모델은 가짜다 (스프링 문맥 없이 돈다). 진짜 모델로 한 번 돌려 보는 것은 맨 아래 live (환경 변수로만 켠다: 요금이 든다).
 */
class ImageInkLookPainterTest {

    private static final byte[] SIDE = "side".getBytes(), BACK = "back".getBytes(), THUMB = "thumb".getBytes();

    private final InkLookRepository looks = mock(InkLookRepository.class);
    private final TamagotchiRepository pets = mock(TamagotchiRepository.class);
    private final PointService points = mock(PointService.class);
    private final MemoryStore store = new MemoryStore();
    private final PetImageFetcher fetcher = mock(PetImageFetcher.class);
    private final ImageGenerationService images = mock(ImageGenerationService.class);
    private final List<InkLook> saved = new ArrayList<>();
    private final User user = User.builder().id(7L).tossUserId("toss_7").build();
    private InkLookService service;
    private ImageInkLookPainter painter;
    private Tamagotchi pet;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        when(looks.save(any(InkLook.class))).thenAnswer(inv -> { saved.add(inv.getArgument(0)); return inv.getArgument(0); });
        when(looks.findByPublicId(anyString())).thenAnswer(inv -> saved.stream().filter(l -> l.getPublicId().equals(inv.getArgument(0))).findFirst());
        when(looks.findByUserIdAndOwnerKeyAndStageAndInkId(any(), anyString(), anyString(), anyString())).thenAnswer(inv -> saved.stream()
                .filter(l -> l.getOwnerKey().equals(inv.getArgument(1)) && l.getStage().equals(inv.getArgument(2)) && l.getInkId().equals(inv.getArgument(3))).findFirst());
        when(points.getWallet(user)).thenReturn(PointWallet.builder().redInk(30).build());
        when(pets.findActiveByUserId(7L)).thenAnswer(inv -> Optional.ofNullable(pet));
        when(fetcher.fetch(anyString())).thenAnswer(inv -> store.files.get((String) inv.getArgument(0)));
        // 그리는 일은 뒤에서 따로 돈다: 여기서는 paintNow 를 손으로 부른다
        service = new InkLookService(looks, pets, mock(OwnDoodleRepository.class), points, store, new InkLookPainter() {
            @Override public boolean ready() { return true; }
            @Override public void paint(String lookPublicId) { }
        }, Clock.systemDefaultZone(), 5);
        painter = new ImageInkLookPainter(images, store, fetcher, service);
        when(images.withOwnHint(any(), any(Supplier.class))).thenAnswer(inv -> ((Supplier<Object>) inv.getArgument(1)).get());
        when(images.ownChild(any(), anyString(), any(), any(), any())).thenReturn(SIDE);
        when(images.ownAdult(any(), anyString(), any(), any())).thenReturn(SIDE);
        when(images.ownRedraw(any(), anyString(), eq(true))).thenReturn(BACK);
        when(images.ownRedraw(any(), anyString(), eq(false))).thenReturn(THUMB);
        when(images.ownFacing(any())).thenReturn("right");
        pet = Tamagotchi.builder().user(user).name("끄적이").evolutionStage(EvolutionStage.BABY).starterId("rabbit").faction("sky").hunger(50).strength(50).build();
        pet.setInkLoadout("lava", null, null);
    }

    @Test
    @DisplayName("스타팅의 스케치: 서버에 든 낙서 그림과 잉크 설명으로 옆모습을 그리고, 그 옆모습으로 뒷모습 · 큰 그림을 그린다. 다 그리면 끄적이가 입기로 한다")
    void paintsChild() {
        String id = service.buy(user).id();
        painter.paintNow(id);
        byte[] baby = ImageInkLookPainter.resource("starters/rabbit/baby.png");
        verify(images).withOwnHint(eq("토끼"), any());
        verify(images).ownChild(eq(baby), eq("image/png"), eq(baby), eq("sky"), notNull());   // 잉크 설명이 들어간다
        verify(images, never()).ownChild(any(), anyString(), any(), any(), isNull());
        verify(images, never()).ownAdult(any(), anyString(), any(), any());
        verify(images, times(2)).ownRedraw(eq(SIDE), anyString(), anyBoolean());
        InkLook l = saved.get(0);
        assertThat(l.isReady()).isTrue();
        assertThat(l.getFacing()).isEqualTo("right");
        assertThat(store.files.get(l.getSideKey())).isEqualTo(SIDE);
        assertThat(l.getSideKey()).contains("/" + id + "/child.");
        assertThat(l.getBackKey()).contains("/child-back.");
        assertThat(l.getThumbKey()).contains("/child-thumb.");
        assertThat(pet.getPendingLookId()).isEqualTo(id);
    }

    @Test
    @DisplayName("완성작은 완성작의 길로 그린다 (입고 있는 스케치에서). 그리다 멈춘 뒤에는 있는 옆모습을 받아 없는 것만 그린다")
    void paintsAdultAndResumes() {
        String child = service.buy(user).id();
        painter.paintNow(child);
        pet.evolve(EvolutionStage.CHILD);
        pet.setInkLoadout("phoenix", null, null);
        String adult = service.buy(user).id();
        when(images.ownRedraw(any(), anyString(), eq(false))).thenThrow(new IllegalStateException("그림 모델이 대답하지 않았어요"));
        painter.paint(adult);   // 큰 그림에서 멈춘다
        verify(images).ownAdult(any(), eq("image/png"), eq(SIDE), notNull());   // 입고 있는 잉크 스케치(SIDE)에서 자란다
        InkLook l = saved.get(1);
        assertThat(l.getStatus()).isEqualTo(InkLook.FAILED);
        assertThat(l.missing()).containsExactly("thumb");
        assertThat(pet.getPendingLookId()).isNull();

        service.retry(user, adult);
        org.mockito.Mockito.doReturn(THUMB).when(images).ownRedraw(any(), anyString(), eq(false));
        painter.paintNow(adult);
        verify(images, times(1)).ownAdult(any(), anyString(), any(), any());   // 옆모습은 다시 그리지 않는다
        assertThat(l.isReady()).isTrue();
        assertThat(pet.getPendingLookId()).isEqualTo(adult);
    }

    /**
     * 진짜 그림 모델로 스타팅의 잉크 모습 한 벌을 그려 본다. 요금이 든다(세 장에 10센트쯤): 주인에게 묻고, 손으로만 돌린다.
     *   INK_LOOK_LIVE=1 OPENAI_API_KEY=… INK_LOOK_STARTER=rabbit INK_LOOK_INK=lava INK_LOOK_OUT=폴더 ./gradlew test --tests "*ImageInkLookPainterTest.live" --rerun
     *   INK_LOOK_SIDE_ONLY=1 이면 옆모습 한 장만 (3.5센트쯤)
     *   INK_LOOK_STAGE=adult 면 완성작 한 벌: 스케치를 잉크 모습으로 입은 것으로 치고 그 모습에서 자란다.
     *     INK_LOOK_BASE=스케치.png (앞서 뽑은 잉크 스케치. 없으면 스타팅의 원래 스케치) · INK_LOOK_ADULT_INK=완성작에 바를 잉크 (없으면 같은 잉크)
     */
    @Test
    @EnabledIfEnvironmentVariable(named = "INK_LOOK_LIVE", matches = "1")
    void live() throws Exception {
        ImageGenerationService real = realImages();
        Path out = Path.of(System.getenv().getOrDefault("INK_LOOK_OUT", "build/ink-look-live"));
        Files.createDirectories(out);
        store.dir = out;
        String starter = System.getenv().getOrDefault("INK_LOOK_STARTER", "rabbit"), ink = System.getenv().getOrDefault("INK_LOOK_INK", "lava");
        pet = Tamagotchi.builder().user(user).name("끄적이").evolutionStage(EvolutionStage.BABY).starterId(starter).hunger(50).strength(50).build();
        pet.setInkLoadout(ink, null, null);
        if ("adult".equals(System.getenv("INK_LOOK_STAGE"))) {
            // 스케치의 잉크 모습을 그린 것으로 치고(그림은 INK_LOOK_BASE) 그 모습으로 자란 뒤, 완성작에 잉크를 바른다
            String child = service.buy(user).id();
            String baseFile = System.getenv("INK_LOOK_BASE");
            byte[] base = baseFile != null ? Files.readAllBytes(Path.of(baseFile)) : ImageInkLookPainter.resource("starters/" + starter + "/child.png");
            store.dir = null;
            service.painted(child, "side", store.put(child, "child", new PetImage(base, "image/png", "png")), "right");
            service.painted(child, "back", "skip", null);
            service.painted(child, "thumb", "skip", null);
            service.finished(child);
            pet.evolve(EvolutionStage.CHILD);
            assertThat(pet.lookId("child")).isEqualTo(child);
            pet.setInkLoadout(System.getenv().getOrDefault("INK_LOOK_ADULT_INK", ink), null, null);
            store.dir = out;
        }
        String id = service.buy(user).id();
        if ("1".equals(System.getenv("INK_LOOK_SIDE_ONLY"))) {   // 뒷모습 · 큰 그림은 있는 것으로 쳐서 옆모습만 그린다
            service.painted(id, "back", "skip", null);
            service.painted(id, "thumb", "skip", null);
        }
        long t0 = System.currentTimeMillis();
        new ImageInkLookPainter(real, store, fetcher, service).paint(id);
        InkLook l = saved.get(saved.size() - 1);
        System.out.println("잉크 진화 live: " + starter + " + " + l.getInkId() + " (" + l.getStage() + ") → " + l.getStatus() + " · " + (System.currentTimeMillis() - t0) / 1000 + "초 · " + l.getFailReason() + " · 바라보는 쪽 " + l.getFacing());
        assertThat(l.getStatus()).isEqualTo(InkLook.READY);
    }

    /** 진짜 그림 모델을 손으로 조립한다 (스프링 · Redis 없이. 설정은 운영과 같게: v6). ImageOwnDoodlePainterTest 의 것과 같다 */
    private static ImageGenerationService realImages() {
        ObjectMapper om = new ObjectMapper();
        String key = System.getenv("OPENAI_API_KEY");
        ImageGenerationService real = new ImageGenerationService(om);
        for (Map.Entry<String, Object> f : Map.<String, Object>of("stabilityApiKey", "unused", "provider", "openai", "openAiApiKey", key,
                "openAiImageModel", "gpt-image-1-mini", "openAiImageQuality", "medium", "inkStyle", "v6", "keyBackground", true).entrySet()) {
            ReflectionTestUtils.setField(real, f.getKey(), f.getValue());
        }
        DoodleSubjectService subject = new DoodleSubjectService(om);
        SketchDesignService sketchDesign = new SketchDesignService(om, mock(StringRedisTemplate.class));
        FinalDesignService finalDesign = new FinalDesignService(om, mock(StringRedisTemplate.class));
        for (Object s : List.of(subject, sketchDesign, finalDesign)) {
            ReflectionTestUtils.setField(s, "openAiApiKey", key);
            ReflectionTestUtils.setField(s, "visionModel", "gpt-4.1");
        }
        ReflectionTestUtils.setField(real, "doodleSubjectService", subject);
        ReflectionTestUtils.setField(real, "sketchDesignService", sketchDesign);
        ReflectionTestUtils.setField(real, "finalDesignService", finalDesign);
        assertThat(real.ownDoodleReady()).isTrue();
        return real;
    }

    /** 올린 그림을 기억하는 저장소 (dir 이 있으면 파일로도 쓴다: live 에서 눈으로 본다) */
    private static final class MemoryStore implements PetImageStore {
        final Map<String, byte[]> files = new ConcurrentHashMap<>();
        Path dir;
        @Override public boolean enabled() { return true; }
        @Override public String put(String publicId, String stage, PetImage image) {
            String key = PetImage.key(publicId, stage, image);
            files.put(key, image.bytes());
            if (dir != null) {
                try { Files.write(dir.resolve(stage + "." + image.extension()), image.bytes()); } catch (Exception e) { throw new IllegalStateException(e); }
            }
            return key;
        }
        @Override public Optional<String> url(String key) { return Optional.ofNullable(key).map(k -> "https://cdn.test/" + k); }
    }
}
