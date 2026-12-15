package com.tamagochi.tamagochi.service.owndoodle;

import com.tamagochi.tamagochi.domain.owndoodle.EggSketch;
import com.tamagochi.tamagochi.domain.owndoodle.OwnDoodle;
import com.tamagochi.tamagochi.domain.point.PointWallet;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.owndoodle.EggSketchRepository;
import com.tamagochi.tamagochi.repository.owndoodle.OwnDoodleRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.character.ImageGenerationService;
import com.tamagochi.tamagochi.service.character.PhotoRejectedException;
import com.tamagochi.tamagochi.service.point.PointService;
import com.tamagochi.tamagochi.service.storage.PetImage;
import com.tamagochi.tamagochi.service.storage.PetImageFetcher;
import com.tamagochi.tamagochi.service.storage.PetImageStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 사진으로 만든 끄적이를 그리는 일 (2026-12-14): 낙서는 사진용 길(ownPhotoBaby)로 그리고, 올린 뒤 원본 사진을 지운다.
 * 스케치 · 완성작의 "밑그림" 자리에는 앞 단계 그림을 넣는다. 사진 거절이면 PHOTO_REJECTED: 까닭으로 멈춘다(보관함이 그 끄적이를 치운다).
 * ImageOwnDoodlePainterTest 와 같은 꼴: 그림 모델은 가짜, 스프링 문맥 없이.
 */
class ImageOwnDoodlePainterPhotoTest {

    /** 1x1 PNG (사진 자리) */
    private static final String PHOTO = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==";

    private final OwnDoodleRepository doodles = mock(OwnDoodleRepository.class);
    private final PointService points = mock(PointService.class);
    private final EggSketchRepository eggs = mock(EggSketchRepository.class);
    private final MemoryStore store = new MemoryStore();
    private final PetImageFetcher fetcher = mock(PetImageFetcher.class);
    private final ImageGenerationService images = mock(ImageGenerationService.class);
    private final List<OwnDoodle> saved = new ArrayList<>();
    private final List<EggSketch> eggRows = new ArrayList<>();
    private final User user = User.builder().id(7L).tossUserId("toss_7").build();
    private OwnDoodleService service;
    private ImageOwnDoodlePainter painter;

    @BeforeEach
    void setUp() {
        when(doodles.save(any(OwnDoodle.class))).thenAnswer(inv -> { saved.add(inv.getArgument(0)); return inv.getArgument(0); });
        when(doodles.findByUserIdAndRequestId(eq(7L), anyString())).thenAnswer(inv -> saved.stream().filter(d -> d.getRequestId().equals(inv.getArgument(1))).findFirst());
        when(doodles.findByPublicId(anyString())).thenAnswer(inv -> saved.stream().filter(d -> d.getPublicId().equals(inv.getArgument(0))).findFirst());
        when(doodles.findByUserIdOrderByIdDesc(7L)).thenAnswer(inv -> List.copyOf(saved));
        when(doodles.countByUserId(7L)).thenAnswer(inv -> (long) saved.size());
        doAnswer(inv -> { saved.remove(inv.<OwnDoodle>getArgument(0)); return null; }).when(doodles).delete(any(OwnDoodle.class));
        when(points.getWallet(user)).thenReturn(PointWallet.builder().redInk(100).build());
        when(eggs.findByUserId(7L)).thenAnswer(inv -> eggRows.stream().findFirst());
        when(eggs.save(any(EggSketch.class))).thenAnswer(inv -> { eggRows.add(inv.getArgument(0)); return inv.getArgument(0); });
        when(eggs.deleteByUserId(7L)).thenAnswer(inv -> { long n = eggRows.size(); eggRows.clear(); return n; });
        when(fetcher.fetch(anyString())).thenAnswer(inv -> store.files.get(inv.<String>getArgument(0)));
        OwnDoodlePainter recorder = new OwnDoodlePainter() {
            @Override public boolean ready() { return true; }
            @Override public void paint(String id) { }
            @Override public String read(PetImage sketch) { return null; }
        };
        service = spy(new OwnDoodleService(doodles, mock(TamagotchiRepository.class), points, store, recorder, Clock.systemUTC(), 27));
        service.useEggs(eggs);
        painter = new ImageOwnDoodlePainter(images, store, fetcher, service);

        when(images.ownDoodleReady()).thenReturn(true);
        when(images.ownPhotoBaby(any(), anyString())).thenReturn(new ImageGenerationService.OwnImage("photo-baby".getBytes(), "강아지"));
        when(images.ownBaby(any(), anyString(), any())).thenReturn(new ImageGenerationService.OwnImage("baby".getBytes(), "까마귀"));
        when(images.ownChild(any(), anyString(), any(), any())).thenReturn("child".getBytes());
        when(images.ownAdult(any(), anyString(), any())).thenReturn("adult".getBytes());
        when(images.ownRedraw(any(), anyString(), anyBoolean())).thenAnswer(inv -> ("re-" + new String(inv.<byte[]>getArgument(0))).getBytes());
        when(images.ownFacing(any())).thenReturn("right");
        when(images.withOwnHint(any(), any())).thenAnswer(inv -> inv.<java.util.function.Supplier<Object>>getArgument(1).get());
    }

    private String hatchPhoto() {
        service.keepEgg(user, PHOTO, PHOTO, "photo");
        return service.hatch(user, "req-photo-01", "ios", null, null).id();
    }

    @Test
    @DisplayName("사진 일감: 낙서는 ownPhotoBaby 로(ownBaby 는 안 부른다), 낙서를 올린 뒤 원본 사진을 지운다, 이름은 사진에서 읽은 것")
    void photoBaby() {
        String id = hatchPhoto();
        painter.paintNow(id);

        verify(images).ownPhotoBaby(any(), eq("image/png"));
        verify(images, never()).ownBaby(any(), anyString(), any());
        InOrder order = inOrder(service);
        order.verify(service).painted(eq(id), eq("baby"), anyString(), eq("right"));
        order.verify(service).forgetPhoto(id);
        OwnDoodle d = saved.get(0);
        assertThat(d.getSketchData()).isNull();
        assertThat(d.getKind()).isEqualTo("강아지");
        assertThat(d.isReady()).isTrue();
        assertThat(store.files.keySet()).noneMatch(k -> k.contains("/sketch."));   // 사진은 저장소에 없다
    }

    @Test
    @DisplayName("사진 거절(PhotoRejectedException)이면 PHOTO_REJECTED: 까닭으로 멈추고, 보관함이 그 끄적이를 치운다")
    void photoRejected() {
        when(images.ownPhotoBaby(any(), anyString())).thenThrow(new PhotoRejectedException("person"));
        String id = hatchPhoto();
        painter.paint(id);   // paint 는 실패를 삼키고 보관함에 적는다

        verify(service).failed(eq(id), org.mockito.ArgumentMatchers.startsWith(PhotoRejectedException.PREFIX));
        verify(service).failed(id, "PHOTO_REJECTED:person");
        assertThat(saved).isEmpty();
        verify(service, never()).forgetPhoto(anyString());
    }

    @Test
    @DisplayName("사진을 읽지 못한 실패는 거절이 아니다: FAILED 로 남고 사진도 남는다 (다시 그릴 때 쓴다)")
    void photoReadFailureKeepsPhoto() {
        when(images.ownPhotoBaby(any(), anyString())).thenThrow(new IllegalStateException("사진을 읽지 못했어요."));
        String id = hatchPhoto();
        painter.paint(id);
        assertThat(saved).singleElement().satisfies(d -> {
            assertThat(d.getStatus()).isEqualTo(OwnDoodle.FAILED);
            assertThat(d.getSketchData()).isNotNull();
        });
    }

    @Test
    @DisplayName("자라면: 스케치의 '밑그림' 자리에 낙서 그림 바이트, 완성작은 스케치 그림 바이트 (사진은 이미 지워졌다)")
    void laterStagesUseThePreviousDrawing() {
        String id = hatchPhoto();
        painter.paintNow(id);
        byte[] baby = "photo-baby".getBytes();

        assertThat(saved.get(0).grow(1)).isTrue();
        painter.paintNow(id);
        verify(images).ownChild(eq(baby), eq("image/png"), eq(baby), any());

        assertThat(saved.get(0).grow(2)).isTrue();
        painter.paintNow(id);
        verify(images).ownAdult(eq("child".getBytes()), eq("image/png"), eq("child".getBytes()));
        verify(images, never()).ownBaby(any(), anyString(), any());
        assertThat(saved.get(0).isReady()).isTrue();
    }

    @Test
    @DisplayName("그린 끄적이는 전과 같다: ownBaby 로 그리고 forgetPhoto 를 부르지 않는다")
    void drawnUnchanged() {
        service.keepEgg(user, PHOTO, PHOTO);
        String id = service.hatch(user, "req-draw-001", "ios", null, null).id();
        painter.paintNow(id);
        verify(images).ownBaby(any(), eq("image/png"), any());
        verify(images, never()).ownPhotoBaby(any(), anyString());
        verify(service, never()).forgetPhoto(anyString());
    }

    private static final class MemoryStore implements PetImageStore {
        final Map<String, byte[]> files = new ConcurrentHashMap<>();
        @Override public boolean enabled() { return true; }
        @Override public String put(String publicId, String stage, PetImage image) {
            String key = PetImage.key(publicId, stage, image);
            files.put(key, image.bytes());
            return key;
        }
        @Override public Optional<String> url(String key) { return Optional.ofNullable(key).map(k -> "https://cdn.test/" + k); }
    }
}
