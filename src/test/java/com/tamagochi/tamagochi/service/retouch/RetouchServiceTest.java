package com.tamagochi.tamagochi.service.retouch;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamagochi.tamagochi.TowerLunchTestSupport.MutableClock;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.storage.PetImage;
import com.tamagochi.tamagochi.service.storage.PetImageFetcher;
import com.tamagochi.tamagochi.service.storage.PetImageStore;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 그림 보강하기 계산 · 검사 · 저장 (스프링 없이: 가짜 저장소 · 가짜 그림 받기 · 움직이는 시계). 운영 S3 · CDN 에 가지 않는다.
 * 스케치(child) 그림 = RetouchGridTest.gridPng (64칸, 몸 · 테두리 · 눈 두 칸). API 연결은 RetouchApiTest.
 */
class RetouchServiceTest {

    static final ObjectMapper JSON = new ObjectMapper();
    static final String BASE = "public/pets/base/child.00000000.png";
    static final String DATA = "data:image/png;base64,";

    final Map<String, byte[]> s3 = new ConcurrentHashMap<>();
    PetImageStore store;
    MutableClock clock;
    RetouchService service;
    User user;
    Tamagotchi pet;

    @BeforeEach
    void setUp() {
        s3.put(BASE, RetouchGridTest.gridPng());
        store = mock(PetImageStore.class);
        when(store.enabled()).thenReturn(true);
        when(store.put(anyString(), anyString(), any(PetImage.class))).thenAnswer(inv -> {
            PetImage img = inv.getArgument(2);
            String key = PetImage.key(inv.getArgument(0), inv.getArgument(1), img);
            s3.put(key, img.bytes());
            return key;
        });
        PetImageFetcher fetcher = mock(PetImageFetcher.class);
        when(fetcher.fetch(anyString())).thenAnswer(inv -> s3.get(inv.<String>getArgument(0)));

        user = mock(User.class);
        when(user.getId()).thenReturn(7L);
        pet = Tamagotchi.builder().user(user).name("끄적이").evolutionStage(EvolutionStage.CHILD)
                .hunger(30).strength(60).faction("ns").inkMain("rabbit").build();
        pet.saveStageImageKey("child", BASE);
        pet.applySkill("burst", "번개", "#112233,#ffffff,#000000", "spark");
        TamagotchiRepository repository = mock(TamagotchiRepository.class);
        when(repository.findActiveByUserId(anyLong())).thenAnswer(inv -> Optional.of(pet));

        clock = new MutableClock();
        service = new RetouchService(repository, store, fetcher, clock, 40, 5);
    }

    private JsonNode view(String stage) {
        return JSON.valueToTree(service.view(user, stage));
    }

    private JsonNode save(String stage, List<RetouchService.Change> changes) {
        return JSON.valueToTree(service.save(user, stage, changes));
    }

    private JsonNode save(RetouchService.Change... changes) {
        return save("child", List.of(changes));
    }

    private JsonNode revert(String stage) {
        return JSON.valueToTree(service.revert(user, stage));
    }

    private static RetouchService.Change cell(int x, int y, String color) {
        return new RetouchService.Change(x, y, color);
    }

    /** n 칸을 몸 안쪽(21..40, 21..)에서 투명으로 */
    private static List<RetouchService.Change> clearCells(int n) {
        List<RetouchService.Change> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(cell(21 + i % 20, 21 + i / 20, null));
        return out;
    }

    private void later() {
        clock.now = clock.now.plusSeconds(6);
    }

    private static int px(byte[] png, int cx, int cy) throws Exception {
        return ImageIO.read(new ByteArrayInputStream(png)).getRGB(cx * 16 + 8, cy * 16 + 8);
    }

    private static byte[] decoded(JsonNode r) {
        return Base64.getDecoder().decode(r.get("imageBase64").asText().substring(DATA.length()));
    }

    private static void assertCode(ThrowingCallable call, String code) {
        assertThatThrownBy(call).isInstanceOfSatisfying(CodedException.class, e -> assertThat(e.getCode()).isEqualTo(code));
    }

    @Test
    @DisplayName("받기: 64칸 · 쓰인 색 · 처음 칸 · 고칠 수 있는 칸 · 바뀐 칸 없음")
    void viewsOriginal() {
        JsonNode v = view("CHILD");
        assertThat(v.get("editable").asBoolean()).isTrue();
        assertThat(v.get("reason").isNull()).isTrue();
        assertThat(v.get("grid").asInt()).isEqualTo(64);
        assertThat(v.get("palette").toString()).isEqualTo("[\"#112233\",\"#000000\",\"#ffffff\"]");
        assertThat(v.get("cells").size()).isEqualTo(64 * 64);
        assertThat(v.get("cells").get(25 * 64 + 25).asInt()).isEqualTo(2);
        assertThat(v.get("cells").get(0).asInt()).isEqualTo(-1);
        assertThat(v.get("allowed").asText()).hasSize(64 * 64);
        assertThat(v.get("allowed").asText().charAt(19 * 64 + 19)).isEqualTo('1');
        assertThat(v.get("allowed").asText().charAt(0)).isEqualTo('0');
        assertThat(v.get("changes").size()).isZero();
        assertThat(v.get("retouched").asBoolean()).isFalse();
        assertThat(v.get("maxChanges").asInt()).isEqualTo(40);
        assertThat(v.get("minIntervalSeconds").asInt()).isEqualTo(5);
    }

    @Test
    @DisplayName("저장: 새 키로 올리고 그 모습이 새 그림을 가리킨다. 처음 그림은 남고 기술 · 타입 · 잉크는 그대로")
    void savesAndPoints() throws Exception {
        JsonNode r = save(cell(25, 25, "#112233"), cell(30, 19, "#000000"), cell(31, 31, null), cell(22, 22, "#112233"));
        assertThat(r.get("changes").size()).isEqualTo(3);   // (22,22) 는 처음과 같은 색이라 바뀐 칸이 아니다
        assertThat(r.get("retouched").asBoolean()).isTrue();
        assertThat(r.get("pet").get("evolutionStage").asText()).isEqualTo("CHILD");

        String key = pet.getChildImageKey();
        assertThat(key).isNotEqualTo(BASE).startsWith("public/pets/" + pet.getPublicId() + "/child.").endsWith(".png");
        assertThat(s3).containsKey(BASE);   // 처음 그림은 지우지 않는다
        assertThat(pet.getSkillName()).isEqualTo("번개");
        assertThat(pet.getFaction()).isEqualTo("ns");
        assertThat(pet.getInkMain()).isEqualTo("rabbit");

        assertThat(px(s3.get(key), 25, 25)).isEqualTo(RetouchGridTest.BODY);
        assertThat(px(s3.get(key), 30, 19)).isEqualTo(RetouchGridTest.LINE);
        assertThat(px(s3.get(key), 31, 31) >>> 24).isZero();
        assertThat(px(s3.get(key), 30, 25)).isEqualTo(RetouchGridTest.EYE);
        assertThat(decoded(r)).isEqualTo(s3.get(key));

        JsonNode v = view("child");
        assertThat(v.get("changes").size()).isEqualTo(3);
        assertThat(v.get("changes").get(0).get("color").isTextual()).isTrue();
        assertThat(v.get("cells").get(25 * 64 + 25).asInt()).isEqualTo(2);   // 칸은 늘 처음 그림
        assertThat(v.get("retouched").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("목록은 처음 그림 기준 전체: 다음 저장은 지난 저장에 더하지 않고 처음 그림부터 다시 만든다")
    void replacesNotAccumulates() throws Exception {
        save(cell(25, 25, "#112233"));
        later();
        save(cell(30, 25, "#112233"));
        byte[] now = s3.get(pet.getChildImageKey());
        assertThat(px(now, 25, 25)).isEqualTo(RetouchGridTest.EYE);   // 첫 저장의 칸은 처음 색으로
        assertThat(px(now, 30, 25)).isEqualTo(RetouchGridTest.BODY);
    }

    @Test
    @DisplayName("되돌리기: 처음 그림 키로. 빈 목록 저장도 같다. 같은 목록은 같은 키")
    void reverts() {
        save(cell(25, 25, "#112233"));
        String first = pet.getChildImageKey();
        later();
        JsonNode r = revert("child");
        assertThat(pet.getChildImageKey()).isEqualTo(BASE);
        assertThat(r.get("retouched").asBoolean()).isFalse();
        assertThat(r.get("changes").size()).isZero();
        assertThat(decoded(r)).isEqualTo(s3.get(BASE));
        later();
        save(cell(25, 25, "#112233"));
        assertThat(pet.getChildImageKey()).isEqualTo(first);
        later();
        save("child", null);
        assertThat(pet.getChildImageKey()).isEqualTo(BASE);
    }

    @Test
    @DisplayName("같은 모습은 5초에 한 번 (되돌리기 포함), 다른 모습은 따로 센다")
    void tooSoon() {
        save(cell(25, 25, "#112233"));
        assertCode(() -> save(), "RETOUCH_TOO_SOON");
        assertCode(() -> revert("child"), "RETOUCH_TOO_SOON");
        assertCode(() -> revert("adult"), "RETOUCH_NO_IMAGE");   // 다른 모습은 5초에 걸리지 않는다 (그림이 없어 거절)
        later();
        revert("child");
    }

    @Test
    @DisplayName("검사: 없는 색 · 그림 바깥 · 격자 밖 · 같은 칸 두 번 · 40칸 넘게 · 모르는 모습. 40칸은 된다")
    void checks() {
        assertCode(() -> save(cell(25, 25, "#123456")), "RETOUCH_BAD_COLOR");
        assertCode(() -> save(cell(25, 25, "blue")), "RETOUCH_BAD_COLOR");
        assertCode(() -> save(cell(2, 2, "#112233")), "RETOUCH_OUTSIDE");
        assertCode(() -> save(cell(30, 18, "#112233")), "RETOUCH_OUTSIDE");   // 테두리에서 두 칸
        assertCode(() -> save(cell(64, 2, "#112233")), "RETOUCH_OUTSIDE");
        assertCode(() -> save(cell(-1, 2, null)), "RETOUCH_OUTSIDE");
        assertCode(() -> save(new RetouchService.Change(null, 2, null)), "RETOUCH_OUTSIDE");
        assertCode(() -> save(cell(25, 25, "#112233"), cell(25, 25, null)), "RETOUCH_DUPLICATE");
        assertCode(() -> save("child", clearCells(41)), "RETOUCH_TOO_MANY");
        assertCode(() -> revert("sketch"), "RETOUCH_BAD_STAGE");
        assertCode(() -> revert(null), "RETOUCH_BAD_STAGE");
        verify(store, never()).put(anyString(), anyString(), any(PetImage.class));
        assertThat(pet.getChildImageKey()).isEqualTo(BASE);
        assertThat(pet.getRetouchJson()).isNull();

        save("child", clearCells(40));
        assertThat(pet.getChildImageKey()).isNotEqualTo(BASE);
    }

    @Test
    @DisplayName("그림 없는 모습은 NO_IMAGE, 칸 없는 그림은 NOT_PIXEL_GRID, 못 받으면 IMAGE_UNAVAILABLE, 저장소가 꺼져 있으면 NO_IMAGE")
    void notEditable() {
        JsonNode adult = view("adult");
        assertThat(adult.get("editable").asBoolean()).isFalse();
        assertThat(adult.get("reason").asText()).isEqualTo("NO_IMAGE");
        assertThat(adult.has("cells")).isFalse();
        assertCode(() -> save("adult", List.of()), "RETOUCH_NO_IMAGE");

        s3.put(BASE, RetouchGridTest.smoothPng());
        assertThat(view("child").get("reason").asText()).isEqualTo("NOT_PIXEL_GRID");
        assertCode(() -> save(), "RETOUCH_NOT_GRID");

        s3.remove(BASE);
        assertThat(view("child").get("reason").asText()).isEqualTo("IMAGE_UNAVAILABLE");
        assertCode(() -> save(), "RETOUCH_IMAGE_UNAVAILABLE");

        when(store.enabled()).thenReturn(false);
        assertThat(view("child").get("reason").asText()).isEqualTo("NO_IMAGE");
        assertCode(() -> save(), "RETOUCH_NO_IMAGE");
    }

    @Test
    @DisplayName("그림이 다른 길로 바뀌면(다시 그리기 등) 보강 기록은 버리고 새 그림이 처음 그림이 된다")
    void staleRecord() {
        save(cell(25, 25, "#112233"));
        String other = "public/pets/base/child.11111111.png";
        s3.put(other, RetouchGridTest.gridPng());
        pet.saveStageImageKey("child", other);

        JsonNode v = view("child");
        assertThat(v.get("changes").size()).isZero();
        assertThat(v.get("retouched").asBoolean()).isFalse();
        later();
        revert("child");
        assertThat(pet.getChildImageKey()).isEqualTo(other);
    }

    @Test
    @DisplayName("모습마다 따로 기억한다 (낙서를 고쳐도 스케치 기록은 그대로)")
    void perStage() {
        String baby = "public/pets/base/baby.22222222.png";
        s3.put(baby, RetouchGridTest.gridPng());
        pet.saveStageImageKey("baby", baby);
        save(cell(25, 25, "#112233"));
        save("baby", List.of(cell(30, 25, "#000000")));
        assertThat(pet.getBabyImageKey()).isNotEqualTo(baby);
        assertThat(view("child").get("changes").get(0).get("x").asInt()).isEqualTo(25);
        assertThat(view("baby").get("changes").get(0).get("x").asInt()).isEqualTo(30);
        later();
        revert("baby");
        assertThat(pet.getBabyImageKey()).isEqualTo(baby);
        assertThat(view("child").get("retouched").asBoolean()).isTrue();
    }
}
