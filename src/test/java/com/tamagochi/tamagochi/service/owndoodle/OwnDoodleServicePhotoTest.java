package com.tamagochi.tamagochi.service.owndoodle;

import com.tamagochi.tamagochi.domain.owndoodle.EggSketch;
import com.tamagochi.tamagochi.domain.owndoodle.OwnDoodle;
import com.tamagochi.tamagochi.domain.point.PointWallet;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.owndoodle.EggSketchRepository;
import com.tamagochi.tamagochi.repository.owndoodle.OwnDoodleRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.character.PhotoRejectedException;
import com.tamagochi.tamagochi.service.character.PhotoSubject;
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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 사진으로 만든 알 (2026-12-14): 사진은 저장소(공개 주소)에 올리지 않고 끄적이 행에만 두었다가 낙서를 그리면 지운다.
 * 사진 확인(checkPhoto) · 사진 거절이면 끄적이를 치워 첫 한 마리 몫을 돌려준다. 그린 알은 전과 같다.
 * OwnDoodleServiceTest 와 같은 꼴: 스프링 문맥 없이, 저장소 · 지갑 · 그리는 일은 가짜.
 */
class OwnDoodleServicePhotoTest {

    /** 1x1 PNG (사진 자리에도 쓴다: 서비스는 그림 내용을 보지 않는다) */
    private static final String PHOTO = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==";
    private static final String PHOTO_BASE64 = PHOTO.substring(PHOTO.indexOf(',') + 1);
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 6, 21, 0);

    private final OwnDoodleRepository doodles = mock(OwnDoodleRepository.class);
    private final PointService points = mock(PointService.class);
    private final EggSketchRepository eggs = mock(EggSketchRepository.class);
    private final CountingStore store = new CountingStore();
    private final PhotoPainter painter = new PhotoPainter();
    private final List<OwnDoodle> saved = new ArrayList<>();
    private final List<EggSketch> eggRows = new ArrayList<>();
    private final User user = User.builder().id(7L).tossUserId("toss_7").build();
    private OwnDoodleService service;

    @BeforeEach
    void setUp() {
        service = new OwnDoodleService(doodles, mock(TamagotchiRepository.class), points, store, painter, Clock.fixed(Instant.parse("2026-12-06T12:00:00Z"), ZoneId.of("Asia/Seoul")), 27);
        when(doodles.save(any(OwnDoodle.class))).thenAnswer(inv -> { saved.add(inv.getArgument(0)); return inv.getArgument(0); });
        when(doodles.findByUserIdAndRequestId(eq(7L), anyString())).thenAnswer(inv -> saved.stream().filter(d -> d.getRequestId().equals(inv.getArgument(1))).findFirst());
        when(doodles.findByPublicId(anyString())).thenAnswer(inv -> saved.stream().filter(d -> d.getPublicId().equals(inv.getArgument(0))).findFirst());
        when(doodles.findByUserIdOrderByIdDesc(7L)).thenAnswer(inv -> List.copyOf(saved));
        when(doodles.countByUserId(7L)).thenAnswer(inv -> saved.stream().filter(d -> d.getUserId().equals(7L)).count());
        doAnswer(inv -> { saved.remove(inv.<OwnDoodle>getArgument(0)); return null; }).when(doodles).delete(any(OwnDoodle.class));
        when(points.getWallet(user)).thenAnswer(inv -> PointWallet.builder().redInk(0).build());
        when(eggs.findByUserId(7L)).thenAnswer(inv -> eggRows.stream().findFirst());
        when(eggs.save(any(EggSketch.class))).thenAnswer(inv -> { eggRows.add(inv.getArgument(0)); return inv.getArgument(0); });
        when(eggs.deleteByUserId(7L)).thenAnswer(inv -> { long n = eggRows.size(); eggRows.clear(); return n; });
        service.useEggs(eggs);
    }

    @Test
    @DisplayName("(가) 사진 알을 깨우면: 끄적이는 사진 · 밑그림 키 없음 · sketch_data 에 사진 base64 · 저장소에 밑그림을 올리지 않는다 · 알은 지운다")
    void photoEggHatch() {
        service.keepEgg(user, PHOTO, PHOTO, "photo");
        assertThat(eggRows).singleElement().satisfies(e -> assertThat(e.isPhoto()).isTrue());

        OwnDoodleViews.Item item = service.hatch(user, "req-photo-01", "ios", null, null);

        assertThat(item.status()).isEqualTo("PAINTING");
        assertThat(item.sketch()).isNull();   // 공개 주소가 없다
        OwnDoodle d = saved.get(0);
        assertThat(d.isPhoto()).isTrue();
        assertThat(d.getSketchKey()).isNull();
        assertThat(d.getSketchData()).isEqualTo(PHOTO_BASE64);
        assertThat(store.puts).doesNotContain("sketch");
        assertThat(eggRows).isEmpty();
        assertThat(painter.asked).containsExactly(item.id());
        assertThat(service.job(item.id()).orElseThrow().photo()).isTrue();
    }

    @Test
    @DisplayName("(나) 그린 알(source 없음 · draw)은 전과 같다: 저장소에 밑그림을 올리고, 끄적이는 사진이 아니다")
    void drawnEggUnchanged() {
        service.keepEgg(user, PHOTO, PHOTO);
        assertThat(eggRows.get(0).isPhoto()).isFalse();
        OwnDoodleViews.Item item = service.hatch(user, "req-draw-001", "ios", null, null);
        OwnDoodle d = saved.get(0);
        assertThat(d.isPhoto()).isFalse();
        assertThat(d.getSketchKey()).contains("/sketch.");
        assertThat(d.getSketchData()).isNull();
        assertThat(store.puts).containsExactly("sketch");
        assertThat(item.sketch()).startsWith("https://cdn.test/");
        assertThat(service.job(item.id()).orElseThrow().photo()).isFalse();

        // "draw" 라고 적어 보내도 같다. 사진 알을 그린 알로 다시 맡기면 사진 표시가 지워진다
        saved.clear(); store.puts.clear();
        service.keepEgg(user, PHOTO, PHOTO, "photo");
        service.keepEgg(user, PHOTO, PHOTO, "draw");
        assertThat(eggRows).singleElement().satisfies(e -> assertThat(e.isPhoto()).isFalse());
        service.hatch(user, "req-draw-002", "ios", null, null);
        assertThat(store.puts).containsExactly("sketch");
    }

    @Test
    @DisplayName("(다) 모르는 source 는 BAD_SOURCE (알을 맡기지 않는다)")
    void badSource() {
        assertThatThrownBy(() -> service.keepEgg(user, PHOTO, PHOTO, "weird")).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "BAD_SOURCE");
        assertThat(eggRows).isEmpty();
    }

    @Test
    @DisplayName("(라) 사진 확인: 쓸 수 있으면 ok · 이름, 사람이면 ok=false · person, 읽지 못하면 PHOTO_UNREADABLE. data URL 과 맨 base64 둘 다 받는다")
    void checkPhoto() {
        painter.next = new PhotoSubject(true, "", "a beagle", "animal", true, "강아지", "a beagle with brown ears");
        assertThat(service.checkPhoto(user, PHOTO)).isEqualTo(new OwnDoodleViews.PhotoCheck(true, null, "강아지"));
        assertThat(service.checkPhoto(user, PHOTO_BASE64).ok()).isTrue();
        assertThat(painter.photos).hasSize(2).allSatisfy(p -> assertThat(p.bytes()).isNotEmpty());

        painter.next = new PhotoSubject(true, "", "a child", "person", true, "아이", "a smiling child");
        assertThat(service.checkPhoto(user, PHOTO)).isEqualTo(new OwnDoodleViews.PhotoCheck(false, "person", null));

        painter.next = new PhotoSubject(false, "no_subject", "a landscape", "object", false, "풍경", "hills");
        assertThat(service.checkPhoto(user, PHOTO)).isEqualTo(new OwnDoodleViews.PhotoCheck(false, "no_subject", null));

        painter.next = null;
        assertThatThrownBy(() -> service.checkPhoto(user, PHOTO)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "PHOTO_UNREADABLE");

        assertThatThrownBy(() -> service.checkPhoto(user, " ")).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "NO_SKETCH");
        assertThatThrownBy(() -> service.checkPhoto(user, "data:image/png;base64,@@@")).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "NO_SKETCH");
        painter.ready = false;
        assertThatThrownBy(() -> service.checkPhoto(user, PHOTO)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "OWN_DOODLE_NOT_READY");
    }

    @Test
    @DisplayName("(라) 사진 확인은 밑그림 읽기와 하루 몫(READS_PER_DAY)을 같이 쓴다: 넘으면 OWN_DOODLE_READ_LIMIT")
    void checkPhotoSharesDailyReads() {
        painter.next = new PhotoSubject(true, "", "a beagle", "animal", true, "강아지", "a beagle");
        for (int i = 0; i < OwnDoodleService.READS_PER_DAY - 1; i++) service.read(user, PHOTO_BASE64);
        assertThat(service.checkPhoto(user, PHOTO).ok()).isTrue();   // 30번째
        assertThatThrownBy(() -> service.checkPhoto(user, PHOTO)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "OWN_DOODLE_READ_LIMIT");
        assertThatThrownBy(() -> service.read(user, PHOTO_BASE64)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "OWN_DOODLE_READ_LIMIT");
    }

    @Test
    @DisplayName("(마) 사진 거절로 멈추면 그 끄적이를 치운다: 다음 알을 맡기면 ALREADY_HATCHED 없이 다시 깨울 수 있다")
    void photoRejectedFreesFirstOne() {
        service.keepEgg(user, PHOTO, PHOTO, "photo");
        String id = service.hatch(user, "req-photo-01", "ios", null, null).id();
        service.failed(id, PhotoRejectedException.PREFIX + "person");

        assertThat(saved).isEmpty();
        assertThat(service.shelf(user).doodles()).isEmpty();
        assertThat(service.job(id)).isEmpty();
        assertThatThrownBy(() -> service.hatch(user, "req-photo-02", "ios", null, null)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "NO_EGG");

        service.keepEgg(user, PHOTO, PHOTO, "photo");
        OwnDoodleViews.Item again = service.hatch(user, "req-photo-02", "ios", null, null);
        assertThat(again.status()).isEqualTo("PAINTING");
        assertThat(saved).hasSize(1);
    }

    @Test
    @DisplayName("(바) 거절이 아닌 까닭(읽지 못함 등)은 전처럼 FAILED 로 남고 다시 그릴 수 있다 (12/16: 값 없는 끄적이의 거절은 그림이든 사진이든 치운다 — OwnDoodleServiceUnsafeTest)")
    void otherFailuresStay() {
        service.keepEgg(user, PHOTO, PHOTO);
        String drawn = service.hatch(user, "req-draw-001", "ios", null, null).id();
        service.failed(drawn, "OpenAI 응답 없음");
        assertThat(saved).singleElement().satisfies(d -> assertThat(d.getStatus()).isEqualTo(OwnDoodle.FAILED));
        assertThat(service.shelf(user).doodles().get(0).canRetry()).isTrue();

        saved.clear();
        service.keepEgg(user, PHOTO, PHOTO, "photo");
        String photo = service.hatch(user, "req-photo-01", "ios", null, null).id();
        service.failed(photo, "사진을 읽지 못했어요.");
        assertThat(saved).singleElement().satisfies(d -> {
            assertThat(d.getStatus()).isEqualTo(OwnDoodle.FAILED);
            assertThat(d.getSketchData()).isEqualTo(PHOTO_BASE64);   // 다시 그릴 때 쓴다
        });
        assertThat(service.shelf(user).doodles().get(0).canRetry()).isTrue();
    }

    @Test
    @DisplayName("(사) forgetPhoto: 사진 끄적이의 sketch_data 를 지운다. 그린 끄적이(저장소가 꺼져 sketch_data 에 둔 밑그림)는 건드리지 않는다")
    void forgetPhoto() {
        service.keepEgg(user, PHOTO, PHOTO, "photo");
        String id = service.hatch(user, "req-photo-01", "ios", null, null).id();
        service.forgetPhoto(id);
        assertThat(saved.get(0).getSketchData()).isNull();
        assertThat(saved.get(0).isPhoto()).isTrue();
        service.forgetPhoto("no-such-doodle");   // 없는 끄적이는 조용히 넘어간다

        OwnDoodle drawn = OwnDoodle.bought(8L, "req-other-01", null, 0, NOW);
        drawn.keepSketch(null, PHOTO_BASE64);
        drawn.forgetPhoto();
        assertThat(drawn.getSketchData()).isEqualTo(PHOTO_BASE64);
    }

    @Test
    @DisplayName("예전 앱(출처 없음)이 같은 사진 알을 다시 맡기면 사진 알 그대로, 다른 그림을 맡기면 그린 알이 된다. 깨우면 사진은 저장소에 올라가지 않는다")
    void keepAgainWithoutSource() {
        service.keepEgg(user, PHOTO, PHOTO, "photo");
        service.keepEgg(user, PHOTO, PHOTO, null);   // 같은 사진 · 출처 없음
        assertThat(eggRows).singleElement().satisfies(e -> assertThat(e.isPhoto()).isTrue());
        service.keepEgg(user, PHOTO, PHOTO);          // 출처를 받지 않는 예전 길
        assertThat(eggRows.get(0).isPhoto()).isTrue();

        service.hatch(user, "req-photo-01", "ios", null, null);
        assertThat(saved.get(0).isPhoto()).isTrue();
        assertThat(store.puts).doesNotContain("sketch");

        saved.clear();
        service.keepEgg(user, PHOTO, PHOTO, "photo");
        String other = PHOTO.replace("png", "jpeg");  // 다른 그림
        service.keepEgg(user, other, PHOTO, null);
        assertThat(eggRows).singleElement().satisfies(e -> {
            assertThat(e.isPhoto()).isFalse();
            assertThat(e.getSketch()).isEqualTo(other);
        });
    }

    /** 무엇을 올렸는지 적어 두는 저장소 */
    private static final class CountingStore implements PetImageStore {
        final List<String> puts = new ArrayList<>();
        @Override public boolean enabled() { return true; }
        @Override public String put(String publicId, String stage, PetImage image) { puts.add(stage); return PetImage.key(publicId, stage, image); }
        @Override public Optional<String> url(String key) { return Optional.ofNullable(key).map(k -> "https://cdn.test/" + k); }
    }

    /** 사진 읽기 답을 정해 두는 가짜 */
    private static final class PhotoPainter implements OwnDoodlePainter {
        boolean ready = true;
        PhotoSubject next;
        final List<String> asked = new ArrayList<>();
        final List<PetImage> photos = new ArrayList<>();
        @Override public boolean ready() { return ready; }
        @Override public void paint(String doodlePublicId) { asked.add(doodlePublicId); }
        @Override public String read(PetImage sketch) { return "거북이"; }
        @Override public PhotoSubject readPhoto(PetImage photo) { photos.add(photo); return next; }
    }
}
