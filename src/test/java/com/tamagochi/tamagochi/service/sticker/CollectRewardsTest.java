package com.tamagochi.tamagochi.service.sticker;

import com.tamagochi.tamagochi.domain.sticker.PackPay;
import com.tamagochi.tamagochi.domain.sticker.StickerCatalog;
import com.tamagochi.tamagochi.domain.sticker.StickerHuntDrop;
import com.tamagochi.tamagochi.domain.sticker.StickerSource;
import com.tamagochi.tamagochi.domain.sticker.StickerStock;
import com.tamagochi.tamagochi.domain.sticker.StickerTier;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
import com.tamagochi.tamagochi.service.economy.InkQuestService;
import com.tamagochi.tamagochi.service.economy.TodayService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 모으는 재미 (rank-collect-design.md 4절): 두루마리 보상(절반 · 전부 · 다 모음, 한 번만) · 계책 퀘스트(CARD 세기, 계책 한 장 보상)
 * · 사냥 덤의 owned · total · firstTier. 스티커 앱(StickerTestSupport, 두루마리 스위치는 로컬 · 테스트 기본 켬)을 같이 쓴다.
 */
class CollectRewardsTest extends StickerTestSupport {

    @Autowired StickerScrollService scroll;
    @Autowired InkQuestService quests;
    @Autowired TodayService today;
    @Autowired MockMvc mvc;
    @Autowired AuthTokenService tokens;

    private User user;

    @BeforeEach
    void setUp() {
        clock.now = Instant.parse("2026-12-02T03:00:00Z");   // 2026-12-02(수) 12:00 KST
        user = newUser(0, 0);
    }

    private List<StickerCatalog.Sticker> of(StickerTier tier) {
        return stickerService.catalog().stickers().stream().filter(s -> s.tier() == tier).toList();
    }

    private void own(List<StickerCatalog.Sticker> list) {
        for (StickerCatalog.Sticker s : list) {
            if (stockRepository.findByUserIdAndStickerId(user.getId(), s.id()).isEmpty()) {
                stockRepository.save(new StickerStock(user.getId(), s.id(), StickerSource.ADMIN, null, Instant.now()));
            }
        }
    }

    private String code(Runnable r) {
        try {
            r.run();
        } catch (CodedException e) {
            return e.getCode();
        }
        return null;
    }

    private StickerScrollService.RewardView reward(StickerScrollService.Scroll s, String id) {
        if ("ALL".equals(id)) return s.all();
        return s.tiers().stream().flatMap(t -> t.rewards().stream()).filter(r -> r.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("두루마리: 등급마다 절반(7 · 5 · 4 · 2) · 전부, 34장 다. 닿으면 한 번만 받는다")
    void scroll() {
        StickerScrollService.Scroll s0 = scroll.view(user);
        assertThat(s0.total()).isEqualTo(34);
        assertThat(s0.owned()).isZero();
        assertThat(s0.tiers()).extracting(StickerScrollService.TierView::size).containsExactly(13, 10, 7, 4);
        assertThat(s0.tiers()).extracting(StickerScrollService.TierView::name).containsExactly("기본", "별", "반짝", "무지개");
        assertThat(reward(s0, "BASIC-half").need()).isEqualTo(7);
        assertThat(reward(s0, "STAR-half").need()).isEqualTo(5);
        assertThat(reward(s0, "SHINY-half").need()).isEqualTo(4);
        assertThat(reward(s0, "RAINBOW-half").need()).isEqualTo(2);
        assertThat(reward(s0, "BASIC-half").ink()).isEqualTo(200);
        assertThat(reward(s0, "STAR-all").ink()).isEqualTo(600);
        assertThat(reward(s0, "SHINY-half").redInk()).isEqualTo(2);
        assertThat(reward(s0, "RAINBOW-all").redInk()).isEqualTo(10);
        assertThat(reward(s0, "ALL").need()).isEqualTo(34);
        assertThat(reward(s0, "ALL").redInk()).isEqualTo(20);

        own(of(StickerTier.BASIC).subList(0, 6));
        assertThat(code(() -> scroll.claim(user, "BASIC-half"))).isEqualTo("REWARD_NOT_DONE");
        own(of(StickerTier.BASIC).subList(0, 7));
        assertThat(reward(scroll.view(user), "BASIC-half").done()).isTrue();
        StickerScrollService.Scroll got = scroll.claim(user, "BASIC-half");
        assertThat(got.granted().ink()).isEqualTo(200);
        assertThat(reward(got, "BASIC-half").claimed()).isTrue();
        assertThat(ink(user)).isEqualTo(200);
        assertThat(code(() -> scroll.claim(user, "BASIC-half"))).isEqualTo("ALREADY_CLAIMED");
        assertThat(ink(user)).isEqualTo(200);
        assertThat(code(() -> scroll.claim(user, "BASIC-all"))).isEqualTo("REWARD_NOT_DONE");
        assertThat(code(() -> scroll.claim(user, "NOPE"))).isEqualTo("UNKNOWN_REWARD");

        stickerService.catalog().stickers().forEach(x -> own(List.of(x)));
        assertThat(scroll.claim(user, "ALL").granted().redInk()).isEqualTo(20);
        assertThat(scroll.claim(user, "RAINBOW-all").granted().redInk()).isEqualTo(10);
        assertThat(red(user)).isEqualTo(30);
        assertThat(code(() -> scroll.claim(user, "ALL"))).isEqualTo("ALREADY_CLAIMED");
        assertThat(red(user)).isEqualTo(30);
        assertThat(transactionRepository.findByIdempotencyKey("scroll-" + user.getId() + "-ALL-red")).isPresent();
    }

    @Test
    @DisplayName("두루마리 API: GET 과 받기 (두 번째 받기는 400 ALREADY_CLAIMED)")
    void scrollApi() throws Exception {
        own(of(StickerTier.RAINBOW).subList(0, 2));
        String bearer = "Bearer " + tokens.issue(user.getTossUserId());
        mvc.perform(get("/api/stickers/scroll/" + user.getTossUserId()).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.owned").value(2))
                .andExpect(jsonPath("$.total").value(34))
                .andExpect(jsonPath("$.tiers[3].tier").value("RAINBOW"))
                .andExpect(jsonPath("$.tiers[3].emoji").value("🌈"))
                .andExpect(jsonPath("$.tiers[3].owned").value(2))
                .andExpect(jsonPath("$.tiers[3].rewards[0].id").value("RAINBOW-half"))
                .andExpect(jsonPath("$.tiers[3].rewards[0].done").value(true))
                .andExpect(jsonPath("$.all.id").value("ALL"));
        String body = "{\"tossUserId\":\"" + user.getTossUserId() + "\"}";
        mvc.perform(post("/api/stickers/scroll/RAINBOW-half/claim").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.granted.id").value("RAINBOW-half"))
                .andExpect(jsonPath("$.granted.redInk").value(3))
                .andExpect(jsonPath("$.tiers[3].rewards[0].claimed").value(true));
        mvc.perform(post("/api/stickers/scroll/RAINBOW-half/claim").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ALREADY_CLAIMED"));
        assertThat(red(user)).isEqualTo(3);
    }

    private InkQuestService.QuestView quest(String id) {
        InkQuestService.Board b = quests.board(user.getId());
        return Stream.concat(b.daily().stream(), b.weekly().stream()).filter(q -> q.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("사냥 덤 stk: 주운 뒤 가진 장수 · 전체 장수, 처음 주운 등급이면 firstTier")
    void huntDropCounts() {
        StickerHuntDrop first = stickerService.huntDrop(user.getId(), "slime", false, true, 0.5, 1);
        assertThat(first.sticker().isNew()).isTrue();
        assertThat(first.sticker().owned()).isEqualTo(1);
        assertThat(first.sticker().total()).isEqualTo(34);
        assertThat(first.sticker().firstTier()).isTrue();
        StickerTier tier = StickerTier.valueOf(first.sticker().tier());
        // 같은 등급의 다른 한 장을 미리 가진 사람: 새 장이어도 firstTier 가 아니다
        own(of(tier).stream().filter(s -> !s.id().equals(first.sticker().id())).limit(1).toList());
        assertThat(stickerService.ownedCount(user.getId())).isEqualTo(2);
        StickerHuntDrop again = stickerService.huntDrop(user.getId(), "slime", false, true, 0.5, 2);   // 같은 값 → 같은 장 → 겹침
        assertThat(again.sticker().id()).isEqualTo(first.sticker().id());
        assertThat(again.sticker().isNew()).isFalse();
        assertThat(again.sticker().firstTier()).isFalse();
        assertThat(again.sticker().owned()).isEqualTo(2);
    }

    @Test
    @DisplayName("계책 퀘스트: 사냥에서 주운 계책만 센다 (퀘스트로 받은 장은 빼고). 10장이면 계책 한 장 (한 번만)")
    void cardQuests() {
        assertThat(quest("d-card-1").count()).isZero();
        assertThat(quest("d-card-1").card()).isZero();
        assertThat(quest("w-card-10").card()).isEqualTo(1);
        assertThat(quest("w-card-10").ink()).isZero();
        assertThat(quest("d-hunt-30").card()).isZero();

        stickerService.huntDrop(user.getId(), "slime", false, true, 0.1, 1);
        assertThat(quest("d-card-1").count()).isEqualTo(1);
        assertThat(quest("d-card-1").done()).isTrue();
        assertThat(today.claimQuest(user, "d-card-1").granted()).isEqualTo(30);
        assertThat(ink(user)).isEqualTo(30);
        assertThat(quest("d-card-1").claimed()).isTrue();

        // 하루 상한(3장)이 있어 날을 넘기며 10장
        stickerService.huntDrop(user.getId(), "slime", false, true, 0.2, 2);
        stickerService.huntDrop(user.getId(), "slime", false, true, 0.3, 3);
        for (int d = 1; d <= 3; d++) {
            clock.advanceDays(1);
            for (int k = 0; k < 3 && quest("w-card-10").count() < 10; k++) stickerService.huntDrop(user.getId(), "slime", false, true, 0.1 * (k + d), k);
        }
        assertThat(quest("w-card-10").count()).isEqualTo(10);
        TodayService.TodayView v = today.claimQuest(user, "w-card-10");
        assertThat(v.granted()).isZero();
        assertThat(v.card()).isNotNull();
        assertThat(v.card().total()).isEqualTo(34);
        assertThat(stockRepository.findByUserIdAndStickerId(user.getId(), v.card().id())).isPresent();
        assertThat(code(() -> quests.claimFull(user, "w-card-10"))).isEqualTo("QUEST_ALREADY_CLAIMED");
        assertThat(openRepository.countByUserIdAndPayAndCreatedAtGreaterThanEqual(user.getId(), PackPay.QUEST, Instant.EPOCH)).isEqualTo(1);
        assertThat(quest("w-card-10").count()).as("퀘스트로 받은 장은 세지 않는다").isEqualTo(10);
    }
}
