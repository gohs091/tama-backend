package com.tamagochi.tamagochi.service.owndoodle;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamagochi.tamagochi.domain.owndoodle.OwnDoodle;
import com.tamagochi.tamagochi.domain.point.PointWallet;
import com.tamagochi.tamagochi.domain.user.User;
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
import org.mockito.InOrder;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 나만의 끄적이를 그리는 일: 차례(낙서 → 스케치 → 완성작, 단계마다 뒷모습 · 큰 그림) · 그리다 멈췄을 때 이어 그리기.
 * 그림 모델은 가짜다 (스프링 문맥 없이 돈다). 진짜 모델로 한 번 돌려 보는 것은 맨 아래 live (환경 변수로만 켠다: 요금이 든다).
 */
class ImageOwnDoodlePainterTest {

    private static final String SKETCH = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==";

    private final OwnDoodleRepository doodles = mock(OwnDoodleRepository.class);
    private final PointService points = mock(PointService.class);
    private final MemoryStore store = new MemoryStore();
    private final PetImageFetcher fetcher = mock(PetImageFetcher.class);
    private final ImageGenerationService images = mock(ImageGenerationService.class);
    private final List<OwnDoodle> saved = new ArrayList<>();
    private final User user = User.builder().id(7L).tossUserId("toss_7").build();
    private final List<String> asked = new ArrayList<>();
    private OwnDoodleService service;
    private ImageOwnDoodlePainter painter;

    @BeforeEach
    void setUp() {
        when(doodles.save(any(OwnDoodle.class))).thenAnswer(inv -> { saved.add(inv.getArgument(0)); return inv.getArgument(0); });
        when(doodles.findByUserIdAndRequestId(eq(7L), anyString())).thenAnswer(inv -> saved.stream().filter(d -> d.getRequestId().equals(inv.getArgument(1))).findFirst());
        when(doodles.findByPublicId(anyString())).thenAnswer(inv -> saved.stream().filter(d -> d.getPublicId().equals(inv.getArgument(0))).findFirst());
        when(doodles.findByUserIdOrderByIdDesc(7L)).thenAnswer(inv -> List.copyOf(saved));
        when(points.getWallet(user)).thenReturn(PointWallet.builder().redInk(100).build());
        when(fetcher.fetch(anyString())).thenAnswer(inv -> store.files.get(inv.<String>getArgument(0)));
        // 보관함이 부르는 그리기는 적어만 두고, 테스트가 paintNow 를 직접 부른다 (같은 스레드에서)
        OwnDoodlePainter recorder = new OwnDoodlePainter() {
            @Override public boolean ready() { return true; }
            @Override public void paint(String id) { asked.add(id); }
            @Override public String read(PetImage sketch) { return null; }
        };
        service = new OwnDoodleService(doodles, mock(TamagotchiRepository.class), points, store, recorder, Clock.systemUTC(), 27);
        painter = new ImageOwnDoodlePainter(images, store, fetcher, service);

        when(images.ownDoodleReady()).thenReturn(true);
        when(images.ownBaby(any(), anyString(), any())).thenReturn(new ImageGenerationService.OwnImage(bytes("baby"), "까마귀"));
        when(images.ownChild(any(), anyString(), any(), any())).thenReturn(bytes("child"));
        when(images.ownAdult(any(), anyString(), any())).thenReturn(bytes("adult"));
        when(images.ownRedraw(any(), anyString(), anyBoolean())).thenAnswer(inv -> bytes("re-" + new String(inv.<byte[]>getArgument(0)) + (inv.<Boolean>getArgument(2) ? "-back" : "-thumb")));
        when(images.ownFacing(any())).thenReturn("right");
        when(images.withOwnHint(any(), any())).thenAnswer(inv -> inv.<java.util.function.Supplier<Object>>getArgument(1).get());
    }

    private static byte[] bytes(String s) {
        return s.getBytes();
    }

    @Test
    @DisplayName("아껴 그리기: 처음에는 낙서 옆모습 한 장. 스케치가 되면 저장소의 낙서를 보고 스케치 · 뒷모습 · 큰 그림, 완성작이 되면 스케치를 보고 세 장 (낙서의 뒷모습 · 큰 그림은 그리지 않는다)")
    void paintsLazily() {
        String id = service.buy(user, SKETCH, "req-0001", "knight").id();
        assertThat(asked).containsExactly(id);
        painter.paintNow(id);
        verify(images).ownBaby(any(), eq("image/png"), eq("knight"));
        verify(images, never()).ownChild(any(), anyString(), any(), any());
        verify(images, never()).ownRedraw(any(), anyString(), anyBoolean());
        assertThat(service.shelf(user).doodles().get(0)).extracting(OwnDoodleViews.Item::status, OwnDoodleViews.Item::painted, OwnDoodleViews.Item::total).containsExactly("READY", 1, 1);
        assertThat(store.files).hasSize(2);   // 밑그림 + 낙서

        assertThat(saved.get(0).grow(1)).isTrue();
        painter.paintNow(id);
        verify(fetcher).fetch(saved.get(0).key("baby"));   // 낙서는 다시 그리지 않고 받아 와서 참고로 쓴다
        verify(images, times(1)).ownBaby(any(), anyString(), any());
        verify(images).ownChild(any(), eq("image/png"), eq(bytes("baby")), eq("knight"));
        verify(images).ownRedraw(bytes("child"), OwnDoodlePrompts.back("child"), true);
        verify(images).ownRedraw(bytes("child"), OwnDoodlePrompts.thumb("child"), false);
        verify(images, never()).ownAdult(any(), anyString(), any());
        assertThat(service.shelf(user).doodles().get(0)).extracting(OwnDoodleViews.Item::status, OwnDoodleViews.Item::painted, OwnDoodleViews.Item::total).containsExactly("READY", 4, 4);

        assertThat(saved.get(0).grow(2)).isTrue();
        painter.paintNow(id);
        verify(images).ownAdult(any(), eq("image/png"), eq(bytes("child")));
        verify(images, times(1)).ownChild(any(), anyString(), any(), any());
        verify(images, never()).ownRedraw(eq(bytes("baby")), anyString(), anyBoolean());
        OwnDoodleViews.Item done = service.shelf(user).doodles().get(0);
        assertThat(done).extracting(OwnDoodleViews.Item::status, OwnDoodleViews.Item::painted, OwnDoodleViews.Item::total).containsExactly("READY", 7, 7);
        assertThat(done.kind()).isEqualTo("까마귀");
        assertThat(done.looks()).allSatisfy(l -> assertThat(l.facing()).isEqualTo("right"));
        assertThat(store.files).hasSize(8);   // 밑그림 + 일곱 장
        assertThat(new String(store.files.get(saved.get(0).key("adult-thumb")))).isEqualTo("re-adult-thumb");
    }

    @Test
    @DisplayName("예전 끄적이(paint_up_to 가 비어 있다): 밑그림 한 장에서 아홉 장, 낙서 → 스케치(낙서를 보고) → 완성작(스케치를 보고), 단계마다 뒷모습 · 큰 그림")
    void paintsAllLegacy() {
        String id = service.buy(user, SKETCH, "req-0001", "knight").id();
        ReflectionTestUtils.setField(saved.get(0), "paintUpTo", null);
        painter.paintNow(id);

        InOrder order = inOrder(images);
        order.verify(images).ownBaby(any(), eq("image/png"), eq("knight"));
        order.verify(images).ownChild(any(), eq("image/png"), eq(bytes("baby")), eq("knight"));
        order.verify(images).ownAdult(any(), eq("image/png"), eq(bytes("child")));
        for (String stage : OwnDoodle.STAGES) {
            verify(images).ownRedraw(bytes(stage), OwnDoodlePrompts.back(stage), true);
            verify(images).ownRedraw(bytes(stage), OwnDoodlePrompts.thumb(stage), false);
        }
        OwnDoodleViews.Item done = service.shelf(user).doodles().get(0);
        assertThat(done.status()).isEqualTo("READY");
        assertThat(done.painted()).isEqualTo(9);
        assertThat(store.files).hasSize(10);   // 밑그림 + 아홉 장
        assertThat(new String(store.files.get(saved.get(0).key("child-back")))).isEqualTo("re-child-back");
    }

    @Test
    @DisplayName("고친 이름: 그리는 동안 그림 분석이 그 이름을 믿게 넘기고(withOwnHint), 낙서를 보고 정한 이름으로 덮어쓰지 않는다. 읽어 보기는 그림 모델의 글 분석만 부른다")
    void hintAndRead() {
        when(images.ownRead(any(), anyString())).thenReturn("강아지");
        assertThat(painter.read(PetImage.fromBase64(SKETCH))).isEqualTo("강아지");
        verify(images, never()).ownBaby(any(), anyString(), any());

        String id = service.buy(user, SKETCH, "req-0001", null, "강아지").id();
        painter.paintNow(id);
        verify(images, times(1)).withOwnHint(eq("강아지"), any());   // 처음에는 낙서 한 장
        assertThat(service.shelf(user).doodles().get(0).kind()).isEqualTo("강아지");   // 낙서가 "까마귀"로 읽혀도 그린 사람의 말이 남는다
    }

    @Test
    @DisplayName("그리다 멈추면: 그린 데까지 남고 FAILED. 다시 그리면 없는 것만 그린다 (이미 그린 옆모습은 받아 와서 참고로만 쓴다)")
    void resumes() {
        String id = service.buy(user, SKETCH, "req-0001").id();
        ReflectionTestUtils.setField(saved.get(0), "paintUpTo", null);   // 예전 끄적이: 아홉 장을 한꺼번에
        when(images.ownAdult(any(), anyString(), any())).thenThrow(new IllegalStateException("완성작 디자인 실패"));
        painter.paint(id);   // paint 는 실패를 삼키고 보관함에 적는다
        OwnDoodleViews.Item stopped = service.shelf(user).doodles().get(0);
        assertThat(stopped.status()).isEqualTo("FAILED");
        assertThat(saved.get(0).getFailReason()).isEqualTo("완성작 디자인 실패");
        assertThat(saved.get(0).missing()).contains("adult", "adult-back", "adult-thumb").doesNotContain("baby", "child");

        org.mockito.Mockito.doReturn(bytes("adult")).when(images).ownAdult(any(), anyString(), any());
        service.retry(user, id);
        painter.paintNow(id);
        assertThat(service.shelf(user).doodles().get(0).status()).isEqualTo("READY");
        verify(images, times(1)).ownBaby(any(), anyString(), any());
        verify(images, times(1)).ownChild(any(), anyString(), any(), any());
        verify(images, times(2)).ownAdult(any(), anyString(), eq(bytes("child")));   // 스케치는 저장소에서 받아 온 것
        verify(images, times(1)).ownRedraw(bytes("baby"), OwnDoodlePrompts.back("baby"), true);
        // 다 그린 것을 또 부르면 아무것도 하지 않는다
        painter.paintNow(id);
        verify(images, times(2)).ownAdult(any(), anyString(), any());
    }

    @Test
    @DisplayName("그릴 준비: 저장소와 그림 모델이 둘 다 돼야 한다. 큰 그림은 512 로 줄인다")
    void readyAndShrink() throws Exception {
        assertThat(painter.ready()).isTrue();
        when(images.ownDoodleReady()).thenReturn(false);
        assertThat(painter.ready()).isFalse();
        verify(images, never()).ownBaby(any(), anyString(), any());

        ByteArrayOutputStream big = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1024, 768, BufferedImage.TYPE_INT_ARGB), "png", big);
        BufferedImage small = ImageIO.read(new ByteArrayInputStream(ImageOwnDoodlePainter.shrink(big.toByteArray(), 512)));
        assertThat(small.getWidth()).isEqualTo(512);
        assertThat(small.getHeight()).isEqualTo(384);
        assertThat(small.getColorModel().hasAlpha()).isTrue();
        assertThat(ImageOwnDoodlePainter.shrink(bytes("그림이 아님"), 512)).isEqualTo(bytes("그림이 아님"));
    }

    /**
     * 진짜 그림 모델로 한 마리를 끝까지 그려 본다. 요금이 든다(아홉 장에 35센트쯤): 주인에게 묻고, 손으로만 돌린다.
     *   OWN_DOODLE_LIVE=1 OPENAI_API_KEY=… OWN_DOODLE_SKETCH=밑그림.png OWN_DOODLE_OUT=폴더 ./gradlew test --tests "*ImageOwnDoodlePainterTest.live"
     */
    @Test
    @EnabledIfEnvironmentVariable(named = "OWN_DOODLE_LIVE", matches = "1")
    void live() throws Exception {
        ImageGenerationService real = realImages();
        Path out = Path.of(System.getenv().getOrDefault("OWN_DOODLE_OUT", "build/own-doodle-live"));
        Files.createDirectories(out);
        store.dir = out;
        ImageOwnDoodlePainter live = new ImageOwnDoodlePainter(real, store, fetcher, service);
        String sketch = "data:image/png;base64," + Base64.getEncoder().encodeToString(Files.readAllBytes(Path.of(System.getenv("OWN_DOODLE_SKETCH"))));
        String id = service.buy(user, sketch, "live-" + System.currentTimeMillis()).id();
        long t0 = System.currentTimeMillis();
        live.paint(id);
        OwnDoodleViews.Item item = service.shelf(user).doodles().get(0);
        System.out.println("나만의 끄적이 live: " + item.status() + " · " + item.painted() + "/" + item.total() + " · " + item.kind() + " · "
                + (System.currentTimeMillis() - t0) / 1000 + "초 · " + saved.get(0).getFailReason() + " · 바라보는 쪽 " + item.looks().stream().map(OwnDoodleViews.Look::facing).toList());
        assertThat(item.status()).isEqualTo("READY");
    }

    /** 진짜 그림 모델을 손으로 조립한다 (스프링 · Redis 없이. 설정은 운영과 같게: v6) */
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

    /**
     * 진짜 그림 모델로 옆모습만 뽑아 본다 (프롬프트를 고쳐 볼 때: 한 장에 3.5센트쯤). 낙서, 그리고 OWN_DOODLE_SIDES=2 면 스케치까지.
     *   OWN_DOODLE_SIDES=1|2 OPENAI_API_KEY=… OWN_DOODLE_SKETCH=밑그림.png OWN_DOODLE_OUT=폴더 ./gradlew test --tests "*ImageOwnDoodlePainterTest.liveSides" --rerun
     */
    @Test
    @EnabledIfEnvironmentVariable(named = "OWN_DOODLE_SIDES", matches = "[12]")
    void liveSides() throws Exception {
        ImageGenerationService real = realImages();
        Path out = Path.of(System.getenv().getOrDefault("OWN_DOODLE_OUT", "build/own-doodle-live"));
        Files.createDirectories(out);
        String file = System.getenv("OWN_DOODLE_SKETCH"), mime = file.toLowerCase().endsWith(".png") ? "image/png" : "image/jpeg";
        byte[] sketch = Files.readAllBytes(Path.of(file));
        ImageGenerationService.OwnImage baby = real.ownBaby(sketch, mime, null);
        Files.write(out.resolve("baby.png"), baby.png());
        System.out.println("나만의 끄적이 liveSides: 낙서 " + baby.kind());
        if ("2".equals(System.getenv("OWN_DOODLE_SIDES"))) Files.write(out.resolve("child.png"), real.ownChild(sketch, mime, baby.png(), null));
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
