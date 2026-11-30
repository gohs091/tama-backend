package com.tamagochi.tamagochi.service.duel;

import com.tamagochi.tamagochi.domain.duel.DuelResult;
import com.tamagochi.tamagochi.domain.sticker.StickerSource;
import com.tamagochi.tamagochi.domain.sticker.StickerStock;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionTrace;
import com.tamagochi.tamagochi.domain.tamagotchi.PetForm;
import com.tamagochi.tamagochi.domain.tamagotchi.PetGrowDay;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.duel.DuelBagRepository;
import com.tamagochi.tamagochi.repository.duel.DuelResultRepository;
import com.tamagochi.tamagochi.repository.sticker.StickerStockRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.PetFormRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.PetGrowDayRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
import com.tamagochi.tamagochi.service.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 듀얼과 스티커를 켠 앱(메모리 DB): 프로필(기록 있는 모습 · 없는 모습 · 알 · 끄적이 없음), 가방(가진 것만 · 수 초과 · 남의 끄적이),
 * 결과 기록(늘 204, 저장이 실패해도 204). Redis 는 쓰지 않는다.
 */
@SpringBootTest(properties = {"tamagotchi.duel.enabled=true", "tamagotchi.sticker.enabled=true"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DuelApiTest {

    @MockitoBean @SuppressWarnings("unused") StringRedisTemplate redisTemplate;
    @MockitoSpyBean DuelResultRepository results;

    @Autowired MockMvc mvc;
    @Autowired AuthTokenService tokens;
    @Autowired UserService userService;
    @Autowired TamagotchiRepository pets;
    @Autowired PetFormRepository forms;
    @Autowired PetGrowDayRepository growDays;
    @Autowired StickerStockRepository stocks;
    @Autowired DuelBagRepository bags;

    private User user;
    private String bearer;

    @BeforeEach
    void setUp() {
        reset(results);
        String toss = "toss_duel_" + System.nanoTime();
        user = userService.createUser(toss, "듀얼");
        bearer = "Bearer " + tokens.issue(toss);
    }

    private Tamagotchi pet(User owner, EvolutionStage stage) {
        return pets.save(Tamagotchi.builder().user(owner).name("끄적이").evolutionStage(stage).hunger(30).strength(60)
                .level(31).exp(0).stageStartLevel(26).weightDg(400).might(170).faction("ns")
                .inkMain(stage == EvolutionStage.CHILD ? "rabbit" : null).build());
    }

    /** to 모습으로 진화한 기록 한 줄 (잉크 칸 main) */
    private void form(User owner, Tamagotchi p, EvolutionStage from, EvolutionStage to, String ink, LocalDateTime at) {
        EvolutionTrace t = new EvolutionTrace(from, to, p.getPublicId(), ink, null, null,
                8, 3, 1, 6, 10, true, false, 61, 230, 55, 80, 0, 4, "ns", false, 0, 4, 2);
        forms.save(new PetForm(owner.getId(), t, "LEGEND", "snowfield", 0.25, 0.75, at));
    }

    private void owns(User owner, String... stickers) {
        for (String s : stickers) stocks.save(new StickerStock(owner.getId(), s, StickerSource.GIFT, "test", Instant.now()));
    }

    private ResultActions me() throws Exception {
        return mvc.perform(get("/api/duel/me/" + user.getTossUserId()).header("Authorization", bearer));
    }

    private ResultActions putBag(String body) throws Exception {
        return mvc.perform(put("/api/duel/bag").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                .content("{\"tossUserId\":\"" + user.getTossUserId() + "\"," + body + "}"));
    }

    // ── 프로필

    @Test
    @DisplayName("완성작: 기록 있는 스케치는 잉크 · 진화 직전 스탯 · 굴림을, 기록 없는 낙서 · 완성작은 잉크 없음(NONE)으로 준다")
    void profileRecordedAndMissing() throws Exception {
        Tamagotchi p = pet(user, EvolutionStage.ADULT);
        form(user, p, EvolutionStage.BABY, EvolutionStage.CHILD, "white-tiger", LocalDateTime.of(2026, 12, 1, 20, 0));
        PetGrowDay d1 = new PetGrowDay(user.getId(), p.getPublicId(), LocalDate.of(2026, 12, 1), LocalDateTime.now());
        d1.add(3, 2, 1, 1, null, null, null, null, 0, 0, 0, 0, LocalDateTime.now());
        PetGrowDay d2 = new PetGrowDay(user.getId(), p.getPublicId(), LocalDate.of(2026, 12, 2), LocalDateTime.now());
        d2.add(5, 0, 0, 0, LocalDateTime.of(2026, 12, 2, 9, 0), null, null, null, 1, 30, 0, 0, LocalDateTime.now());
        growDays.saveAll(List.of(d1, d2));

        me().andExpect(status().isOk())
                .andExpect(jsonPath("$.canDuel").value(true))
                .andExpect(jsonPath("$.why").value(nullValue()))
                .andExpect(jsonPath("$.pet.id").value(p.getPublicId()))
                .andExpect(jsonPath("$.pet.stage").value("ADULT"))
                .andExpect(jsonPath("$.pet.grown").value(2))
                .andExpect(jsonPath("$.pet.might").value(170))
                .andExpect(jsonPath("$.pet.weightDg").value(400))
                .andExpect(jsonPath("$.pet.satiety").value(70))
                .andExpect(jsonPath("$.lineage[0]").value("white-tiger"))
                .andExpect(jsonPath("$.lineage[1]").value(nullValue()))
                .andExpect(jsonPath("$.forms.length()").value(3))
                .andExpect(jsonPath("$.forms[0].stage").value("BABY"))
                .andExpect(jsonPath("$.forms[0].recorded").value(false))
                .andExpect(jsonPath("$.forms[0].inkSource").value("NONE"))
                .andExpect(jsonPath("$.forms[0].ink").value(nullValue()))
                .andExpect(jsonPath("$.forms[0].effectRoll").value(nullValue()))
                .andExpect(jsonPath("$.forms[1].stage").value("CHILD"))
                .andExpect(jsonPath("$.forms[1].duelStage").value(1))
                .andExpect(jsonPath("$.forms[1].recorded").value(true))
                .andExpect(jsonPath("$.forms[1].inkSource").value("RECORDED"))
                .andExpect(jsonPath("$.forms[1].how").value("MANUAL"))
                .andExpect(jsonPath("$.forms[1].ink.id").value("white-tiger"))
                .andExpect(jsonPath("$.forms[1].ink.grade").value("LEGEND"))
                .andExpect(jsonPath("$.forms[1].slots.main").value("white-tiger"))
                .andExpect(jsonPath("$.forms[1].at.level").value(8))
                .andExpect(jsonPath("$.forms[1].at.might").value(61))
                .andExpect(jsonPath("$.forms[1].at.weightDg").value(230))
                .andExpect(jsonPath("$.forms[1].at.sparWins").value(4))
                .andExpect(jsonPath("$.forms[1].effectRoll").value(0.25))
                .andExpect(jsonPath("$.forms[1].effectPick").value(0.75))
                .andExpect(jsonPath("$.forms[1].growUntil.hunts").value(3))
                .andExpect(jsonPath("$.forms[1].growUntil.trainings").value(2))
                .andExpect(jsonPath("$.forms[2].stage").value("ADULT"))
                .andExpect(jsonPath("$.forms[2].recorded").value(false))
                .andExpect(jsonPath("$.grow.days").value(2))
                .andExpect(jsonPath("$.grow.hunts").value(8))
                .andExpect(jsonPath("$.grow.starveMinutes").value(30))
                .andExpect(jsonPath("$.grow.since").value("2026-12-01"));
    }

    @Test
    @DisplayName("스케치: 모습은 둘까지, 다음 진화 잉크(nextInk)를 준다")
    void profileChild() throws Exception {
        pet(user, EvolutionStage.CHILD);
        me().andExpect(status().isOk())
                .andExpect(jsonPath("$.canDuel").value(true))
                .andExpect(jsonPath("$.pet.grown").value(1))
                .andExpect(jsonPath("$.pet.nextInk").value("rabbit"))
                .andExpect(jsonPath("$.forms.length()").value(2))
                .andExpect(jsonPath("$.lineage[0]").value(nullValue()))
                .andExpect(jsonPath("$.grow.days").value(0));
    }

    @Test
    @DisplayName("알이면 듀얼 못 함(EGG), 끄적이가 없으면 NO_PET")
    void profileEggAndNoPet() throws Exception {
        me().andExpect(status().isOk())
                .andExpect(jsonPath("$.canDuel").value(false))
                .andExpect(jsonPath("$.why").value("NO_PET"))
                .andExpect(jsonPath("$.pet").value(nullValue()))
                .andExpect(jsonPath("$.forms.length()").value(0));
        pet(user, EvolutionStage.EGG);
        me().andExpect(status().isOk())
                .andExpect(jsonPath("$.canDuel").value(false))
                .andExpect(jsonPath("$.why").value("EGG"))
                .andExpect(jsonPath("$.pet.stage").value("EGG"))
                .andExpect(jsonPath("$.pet.grown").value(nullValue()))
                .andExpect(jsonPath("$.forms.length()").value(0));
    }

    @Test
    @DisplayName("남의 tossUserId 로는 프로필을 읽지 못한다 (403)")
    void profileOthers() throws Exception {
        User other = userService.createUser("toss_duel_other_" + System.nanoTime(), "남");
        mvc.perform(get("/api/duel/me/" + other.getTossUserId()).header("Authorization", bearer)).andExpect(status().isForbidden());
    }

    // ── 가방

    @Test
    @DisplayName("가방: 처음엔 빈 가방, 가진 스티커는 저장되고(빈 칸 허용) 다시 읽힌다")
    void bagSaveAndRead() throws Exception {
        Tamagotchi p = pet(user, EvolutionStage.CHILD);
        owns(user, "border", "ice", "shadow");
        mvc.perform(get("/api/duel/bag/" + user.getTossUserId()).header("Authorization", bearer)).andExpect(status().isOk())
                .andExpect(jsonPath("$.petId").value(p.getPublicId()))
                .andExpect(jsonPath("$.saved").value(false))
                .andExpect(jsonPath("$.pockets.length()").value(5))
                .andExpect(jsonPath("$.pockets[0]").value(nullValue()));

        putBag("\"petId\":\"" + p.getPublicId() + "\",\"pockets\":[\"border\",\"ice\",null,\"shadow\",null],\"plan\":\"save\"")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.saved").value(true))
                .andExpect(jsonPath("$.pockets[1]").value("ice"))
                .andExpect(jsonPath("$.plan").value("save"));
        // 통째로 바꾼다 (petId 를 빼면 지금 끄적이)
        putBag("\"pockets\":[null,null,\"border\",null,null],\"plan\":null").andExpect(status().isOk());
        mvc.perform(get("/api/duel/bag/" + user.getTossUserId()).header("Authorization", bearer)).andExpect(status().isOk())
                .andExpect(jsonPath("$.saved").value(true))
                .andExpect(jsonPath("$.pockets[0]").value(nullValue()))
                .andExpect(jsonPath("$.pockets[2]").value("border"))
                .andExpect(jsonPath("$.plan").value(nullValue()));
        assertThat(bags.findByPetPublicId(p.getPublicId())).isPresent();
    }

    @Test
    @DisplayName("가방: 가지지 않은 스티커 · 없는 스티커 · 같은 스티커 두 번 · 다섯이 아닌 주머니 · 이상한 작전은 거절하고 바꾸지 않는다")
    void bagRejects() throws Exception {
        Tamagotchi p = pet(user, EvolutionStage.ADULT);
        owns(user, "border");
        putBag("\"pockets\":[\"border\",\"mirror\",null,null,null]").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NOT_OWNED"));
        putBag("\"pockets\":[\"border\",\"nope\",null,null,null]").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("UNKNOWN_STICKER"));
        putBag("\"pockets\":[\"border\",\"border\",null,null,null]").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOO_MANY"));
        putBag("\"pockets\":[\"border\",null,null,null]").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_BAG"));
        putBag("\"pockets\":[\"border\",null,null,null,null],\"plan\":\"전부 걸기\"").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_PLAN"));
        assertThat(bags.findByPetPublicId(p.getPublicId())).isEmpty();
    }

    @Test
    @DisplayName("가방: 남의 끄적이(petId) · 지금이 아닌 끄적이는 거절, 끄적이가 없으면 NO_PET")
    void bagOthersPet() throws Exception {
        putBag("\"pockets\":[null,null,null,null,null]").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NO_PET"));
        mvc.perform(get("/api/duel/bag/" + user.getTossUserId()).header("Authorization", bearer)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NO_PET"));

        pet(user, EvolutionStage.CHILD);
        User other = userService.createUser("toss_duel_other_" + System.nanoTime(), "남");
        Tamagotchi theirs = pet(other, EvolutionStage.ADULT);
        putBag("\"petId\":\"" + theirs.getPublicId() + "\",\"pockets\":[null,null,null,null,null]").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NOT_MY_PET"));
        assertThat(bags.findByPetPublicId(theirs.getPublicId())).isEmpty();
        // 남의 tossUserId 로 저장하려 하면 403
        mvc.perform(put("/api/duel/bag").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tossUserId\":\"" + other.getTossUserId() + "\",\"pockets\":[null,null,null,null,null]}"))
                .andExpect(status().isForbidden());
    }

    // ── 결과

    @Test
    @DisplayName("결과: 늘 204, 따로 저장된다 (가방 · 상대 · 승패 · 턴 · 규칙 판). 이상한 글자는 비운다")
    void resultRecorded() throws Exception {
        Tamagotchi p = pet(user, EvolutionStage.ADULT);
        mvc.perform(post("/api/duel/result").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tossUserId\":\"" + user.getTossUserId() + "\",\"mode\":\"duel\",\"pockets\":[\"border\",null,\"ice\",null,null],"
                                + "\"plan\":\"allin\",\"foe\":{\"kind\":\"SPAR\",\"key\":\"spar-fly-03\",\"grown\":2},\"won\":true,\"turns\":14,"
                                + "\"lifeMe\":22,\"lifeFoe\":0,\"rule\":\"39\",\"round\":null,\"extra\":\"모르는 칸\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(post("/api/duel/result").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tossUserId\":\"" + user.getTossUserId() + "\",\"mode\":\"???\",\"foe\":{\"kind\":\"이름 없는 상대\"},\"won\":null}"))
                .andExpect(status().isNoContent());

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(results.findByUserIdOrderByIdAsc(user.getId())).hasSize(2));
        List<DuelResult> rows = results.findByUserIdOrderByIdAsc(user.getId());
        DuelResult r = rows.get(0);
        assertThat(r.getPetPublicId()).isEqualTo(p.getPublicId());
        assertThat(r.getPetStage()).isEqualTo("ADULT");
        assertThat(r.getDuelMode()).isEqualTo("DUEL");
        assertThat(r.getPockets()).isEqualTo("border,,ice,,");
        assertThat(r.getPlanId()).isEqualTo("allin");
        assertThat(r.getFoeKind()).isEqualTo("SPAR");
        assertThat(r.getFoeKey()).isEqualTo("spar-fly-03");
        assertThat(r.getFoeGrown()).isEqualTo(2);
        assertThat(r.getWon()).isTrue();
        assertThat(r.getTurns()).isEqualTo(14);
        assertThat(r.getRuleVersion()).isEqualTo("39");
        DuelResult odd = rows.get(1);
        assertThat(odd.getDuelMode()).isEqualTo("DUEL");
        assertThat(odd.getFoeKind()).isNull();
        assertThat(odd.getWon()).isNull();
        assertThat(odd.getPockets()).isNull();
    }

    @Test
    @DisplayName("결과: 저장이 실패해도 응답은 204 (끄적이가 없어도 204)")
    void resultFailureDoesNotBlock() throws Exception {
        doThrow(new RuntimeException("DB 내려감")).when(results).save(any(DuelResult.class));
        mvc.perform(post("/api/duel/result").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tossUserId\":\"" + user.getTossUserId() + "\",\"won\":false,\"turns\":3}"))
                .andExpect(status().isNoContent());
        // 실행기가 실패를 삼킨 뒤에도 다음 결과는 받는다
        verify(results, timeout(5000)).save(any(DuelResult.class));
        reset(results);
        mvc.perform(post("/api/duel/result").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tossUserId\":\"" + user.getTossUserId() + "\",\"won\":false,\"turns\":4}"))
                .andExpect(status().isNoContent());
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(results.findByUserIdOrderByIdAsc(user.getId()))
                .extracting(DuelResult::getTurns).containsExactly(4));
    }
}
