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
 * 부적절한 그림 (2026-12-16): 읽기에서 걸리면 DOODLE_REJECTED, 그리다 거절되면 값 없이 만든 끄적이는 치우고
 * 값을 낸 끄적이는 FAILED 로 남기되 다시 그리지 못한다. 보통 실패는 전처럼 다시 그린다.
 * OwnDoodleServiceTest 와 같은 꼴: 스프링 문맥 없이, 저장소 · 지갑 · 그리는 일은 가짜.
 */
class OwnDoodleServiceUnsafeTest {

    /** 1x1 PNG */
    private static final String SKETCH = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==";
    private static final String SKETCH_BASE64 = SKETCH.substring(SKETCH.indexOf(',') + 1);
    private static final String UNSAFE = PhotoRejectedException.PREFIX + "unsafe";
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 16, 21, 0);

    private final OwnDoodleRepository doodles = mock(OwnDoodleRepository.class);
    private final PointService points = mock(PointService.class);
    private final EggSketchRepository eggs = mock(EggSketchRepository.class);
    private final Painter painter = new Painter();
    private final List<OwnDoodle> saved = new ArrayList<>();
    private final List<EggSketch> eggRows = new ArrayList<>();
    private final User user = User.builder().id(7L).tossUserId("toss_7").build();
    private OwnDoodleService service;

    @BeforeEach
    void setUp() {
        PetImageStore store = new PetImageStore() {
            @Override public boolean enabled() { return true; }
            @Override public String put(String publicId, String stage, PetImage image) { return PetImage.key(publicId, stage, image); }
            @Override public Optional<String> url(String key) { return Optional.ofNullable(key).map(k -> "https://cdn.test/" + k); }
        };
        service = new OwnDoodleService(doodles, mock(TamagotchiRepository.class), points, store, painter, Clock.fixed(Instant.parse("2026-12-16T12:00:00Z"), ZoneId.of("Asia/Seoul")), 27);
        when(doodles.save(any(OwnDoodle.class))).thenAnswer(inv -> { saved.add(inv.getArgument(0)); return inv.getArgument(0); });
        when(doodles.findByUserIdAndRequestId(eq(7L), anyString())).thenAnswer(inv -> saved.stream().filter(d -> d.getRequestId().equals(inv.getArgument(1))).findFirst());
        when(doodles.findByPublicId(anyString())).thenAnswer(inv -> saved.stream().filter(d -> d.getPublicId().equals(inv.getArgument(0))).findFirst());
        when(doodles.findByUserIdOrderByIdDesc(7L)).thenAnswer(inv -> List.copyOf(saved));
        when(doodles.countByUserId(7L)).thenAnswer(inv -> (long) saved.size());
        doAnswer(inv -> { saved.remove(inv.<OwnDoodle>getArgument(0)); return null; }).when(doodles).delete(any(OwnDoodle.class));
        when(points.getWallet(user)).thenAnswer(inv -> PointWallet.builder().redInk(100).build());
        when(eggs.findByUserId(7L)).thenAnswer(inv -> eggRows.stream().findFirst());
        when(eggs.save(any(EggSketch.class))).thenAnswer(inv -> { eggRows.add(inv.getArgument(0)); return inv.getArgument(0); });
        when(eggs.deleteByUserId(7L)).thenAnswer(inv -> { long n = eggRows.size(); eggRows.clear(); return n; });
        service.useEggs(eggs);
    }

    /** 값을 낸 끄적이 하나 (첫 한 마리는 값이 없으니 하나를 먼저 둔다) */
    private OwnDoodle paidOne() {
        saved.add(OwnDoodle.bought(7L, "req-old-0001", null, 0, NOW));
        String id = service.buy(user, SKETCH_BASE64, "req-paid-001").id();
        OwnDoodle d = saved.stream().filter(x -> x.getPublicId().equals(id)).findFirst().orElseThrow();
        assertThat(d.getPaidRedInk()).isEqualTo(27);
        return d;
    }

    private OwnDoodleViews.Item viewOf(String id) {
        return service.shelf(user).doodles().stream().filter(i -> i.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("값 없이 만든(알을 깨운) 그린 끄적이가 부적절해서 거절되면 그 행을 치운다: 다음 알을 다시 깨울 수 있다")
    void freeDrawnRejectedIsRemoved() {
        service.keepEgg(user, SKETCH, SKETCH);
        String id = service.hatch(user, "req-hatch-01", "ios", null, null).id();
        service.failed(id, UNSAFE);
        assertThat(saved).isEmpty();
        assertThat(service.job(id)).isEmpty();

        service.keepEgg(user, SKETCH, SKETCH);
        assertThat(service.hatch(user, "req-hatch-02", "ios", null, null).status()).isEqualTo("PAINTING");
    }

    @Test
    @DisplayName("값 없이 만든 끄적이라도 낙서를 이미 그렸으면(데려가 키우는 중일 수 있다) 거절 머리로 실패해도 행을 지우지 않는다")
    void freeWithBabyStays() {
        service.keepEgg(user, SKETCH, SKETCH);
        String id = service.hatch(user, "req-hatch-03", "ios", null, null).id();
        OwnDoodle d = saved.stream().filter(x -> x.getPublicId().equals(id)).findFirst().orElseThrow();
        assertThat(d.getPaidRedInk()).isZero();
        d.keep("baby", "own/" + id + "/baby.png");

        service.failed(id, UNSAFE);

        assertThat(saved).contains(d);
        assertThat(d.getStatus()).isEqualTo(OwnDoodle.FAILED);
        assertThat(d.key("baby")).isNotNull();
        assertThat(service.shelf(user).doodles()).extracting(OwnDoodleViews.Item::id).contains(id);
    }

    @Test
    @DisplayName("값을 낸 끄적이는 거절돼도 지우지 않는다: FAILED 로 남고 canRetry 는 false, 다시 그리기는 DOODLE_REJECTED")
    void paidRejectedStaysWithoutRetry() {
        OwnDoodle d = paidOne();
        service.failed(d.getPublicId(), UNSAFE);
        assertThat(saved).contains(d);
        assertThat(d.getStatus()).isEqualTo(OwnDoodle.FAILED);
        assertThat(viewOf(d.getPublicId()).canRetry()).isFalse();
        assertThatThrownBy(() -> service.retry(user, d.getPublicId())).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "DOODLE_REJECTED");
        assertThat(d.getStatus()).isEqualTo(OwnDoodle.FAILED);
    }

    @Test
    @DisplayName("보통 실패(다른 까닭)는 전처럼: 값을 낸 끄적이도 canRetry true, 다시 그리면 그리는 중으로")
    void ordinaryFailureRetries() {
        OwnDoodle d = paidOne();
        painter.asked.clear();
        service.failed(d.getPublicId(), "이미지 생성 시간 초과");
        assertThat(viewOf(d.getPublicId()).canRetry()).isTrue();
        assertThat(service.retry(user, d.getPublicId()).status()).isEqualTo(OwnDoodle.PAINTING);
        assertThat(painter.asked).containsExactly(d.getPublicId());
    }

    @Test
    @DisplayName("읽어 보기에서 그림이 부적절하면 DOODLE_REJECTED (읽기 몫은 쓴다), 보통 그림은 전처럼 이름")
    void readRejects() {
        painter.reject = true;
        assertThatThrownBy(() -> service.read(user, SKETCH_BASE64)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "DOODLE_REJECTED");
        painter.reject = false;
        assertThat(service.read(user, SKETCH_BASE64).kind()).isEqualTo("거북이");
    }

    @Test
    @DisplayName("그린 사람이 적은 이름(kind)에 금칙어가 있으면 buy · hatch 모두 BAD_KIND, 아무것도 만들지 않는다")
    void bannedKind() {
        saved.add(OwnDoodle.bought(7L, "req-old-0001", null, 0, NOW));
        assertThatThrownBy(() -> service.buy(user, SKETCH_BASE64, "req-kind-001", null, "씨1발놈"))
                .isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "BAD_KIND");
        assertThat(saved).hasSize(1);
        assertThat(service.buy(user, SKETCH_BASE64, "req-kind-002", null, "우리집 초코").status()).isEqualTo("PAINTING");

        saved.clear();
        service.keepEgg(user, SKETCH, SKETCH);
        assertThatThrownBy(() -> service.hatch(user, "req-hatch-k1", "ios", null, "시 발"))
                .isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "BAD_KIND");
        assertThat(saved).isEmpty();
        assertThat(eggRows).hasSize(1);
        assertThat(service.hatch(user, "req-hatch-k2", "ios", null, "콩이").status()).isEqualTo("PAINTING");
    }

    private static final class Painter implements OwnDoodlePainter {
        boolean reject;
        final List<String> asked = new ArrayList<>();
        @Override public boolean ready() { return true; }
        @Override public void paint(String doodlePublicId) { asked.add(doodlePublicId); }
        @Override public String read(PetImage sketch) {
            if (reject) throw new PhotoRejectedException("unsafe");
            return "거북이";
        }
    }
}
