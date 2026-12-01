package com.tamagochi.tamagochi.service.duel;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamagochi.tamagochi.domain.duel.DuelMatch;
import com.tamagochi.tamagochi.domain.duel.engine.DuelMatchView;
import com.tamagochi.tamagochi.domain.duel.engine.DuelRules;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.duel.DuelMatchRepository;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
import com.tamagochi.tamagochi.service.duel.DuelViews.MatchView;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 판 기록 (duel_match): 저장본 → 한 판 계산 · 기록 → 두 사람 각자 기준으로 가린 모양, 다시 보기(같은 판), 남의 판은 못 봄, 규칙이 바뀐 판, 판 보기 API.
 */
class DuelMatchBookTest extends DuelPvpTestSupport {

    private static final ObjectMapper OM = new ObjectMapper();

    @Autowired DuelMatchBook book;
    @Autowired DuelMatchRepository matches;
    @Autowired MockMvc mvc;
    @Autowired AuthTokenService tokens;

    private DuelMatchBook.Recorded play(User a, User b, int seed) {
        DuelMatchBook.Ready ra = book.ready(a), rb = book.ready(b);
        assertThat(ra.ok()).isTrue();
        assertThat(rb.ok()).isTrue();
        return book.record(DuelMatch.FRIENDLY, a.getId(), ra.input(), b.getId(), rb.input(), seed, null);
    }

    /** foe 쪽 덱에서 이름이 남은 딱지는 모두 턴 기록에 나온 것이고, 작전은 가렸다 */
    private static void foeMasked(DuelMatchView.Match m, int foe) throws Exception {
        String turns = OM.writeValueAsString(m.turns());
        DuelMatchView.Side s = m.sides().get(foe);
        assertThat(s.plan()).isNull();
        assertThat(s.deck()).hasSize(5);
        for (DuelMatchView.DeckCard c : s.deck()) {
            if (c.card() == null) assertThat(c.name()).isNull();
            else assertThat(turns).contains("\"" + c.card() + "\"");
        }
    }

    @Test
    @DisplayName("한 판을 남기고 두 사람이 각자 기준으로 가린 판을 받는다. 다시 보면 같은 판이다")
    void recordAndView() throws Exception {
        User a = adult("a", "꼬마"), b = child("b", "콩"), c = user("c");
        DuelMatchBook.Recorded r = play(a, b, 4242);

        DuelMatch row = matches.findById(r.row().getId()).orElseThrow();
        assertThat(row.getKind()).isEqualTo("FRIENDLY");
        assertThat(row.getAUserId()).isEqualTo(a.getId());
        assertThat(row.getBUserId()).isEqualTo(b.getId());
        assertThat(row.getSeed()).isEqualTo(4242);
        assertThat(row.getRuleVersion()).isEqualTo(DuelRules.RULE_VERSION);
        assertThat(row.getWinner()).isIn(0, 1);
        assertThat(row.getAInput()).contains("lastStand").contains("\"save\"");

        MatchView va = r.forA(), vb = r.forB();
        assertThat(va.you()).isZero();
        assertThat(vb.you()).isEqualTo(1);
        assertThat(va.won()).isNotEqualTo(vb.won());
        assertThat(va.foe().petName()).isEqualTo("콩");
        assertThat(va.foe().nickname()).isEqualTo("닉b");
        assertThat(vb.foe().petName()).isEqualTo("꼬마");
        assertThat(va.result().turns()).isEqualTo(row.getTurns()).isEqualTo(va.match().turns().size());
        assertThat(va.replayable()).isTrue();
        // 내 쪽은 그대로, 상대 쪽은 가린다
        assertThat(va.match().sides().get(0).plan()).isEqualTo("save");
        assertThat(va.match().sides().get(0).deck()).extracting(DuelMatchView.DeckCard::card).containsExactlyElementsOf(BAG_ADULT);
        foeMasked(va.match(), 1);
        assertThat(vb.match().sides().get(1).plan()).isEqualTo("counter");
        assertThat(vb.match().sides().get(1).deck()).extracting(DuelMatchView.DeckCard::card).containsExactlyElementsOf(BAG_CHILD);
        foeMasked(vb.match(), 0);
        // 같은 판 (한 번만 판정했다): 턴 수 · 결과가 같다
        assertThat(OM.writeValueAsString(va.match().result())).isEqualTo(OM.writeValueAsString(vb.match().result()));

        // 다시 보기: 저장본(JSON)으로 다시 계산해도 같은 판
        MatchView again = book.view(row.getId(), a.getId()).orElseThrow();
        assertThat(OM.writeValueAsString(again.match())).isEqualTo(OM.writeValueAsString(va.match()));
        MatchView againB = book.view(row.getId(), b.getId()).orElseThrow();
        assertThat(OM.writeValueAsString(againB.match())).isEqualTo(OM.writeValueAsString(vb.match()));
        // 남의 판 · 없는 판
        assertThat(book.view(row.getId(), c.getId())).isEmpty();
        assertThat(book.view(row.getId() + 100_000, a.getId())).isEmpty();
    }

    @Test
    @DisplayName("상대 armWhy 는 상대가 그 턴에 딱지를 켰을 때만, 내 armWhy 는 늘 (받는 사람 기준)")
    void armWhyPerViewer() {
        User a = adult("w1", "꼬마"), b = adult("w2", "달");
        for (int seed : new int[]{11, 222, 3333}) {
            DuelMatchBook.Recorded r = play(a, b, seed);
            for (MatchView v : new MatchView[]{r.forA(), r.forB()}) {
                int foe = 1 - v.you();
                for (DuelMatchView.Turn t : v.match().turns()) {
                    String why = t.sides().get(foe).armWhy();
                    boolean foeArmed = t.steps() != null && t.steps().stream().anyMatch(s -> s.side() == foe && s.card() != null);
                    boolean foeFired = t.sides().get(foe).slots().stream().anyMatch(s -> Boolean.TRUE.equals(s.fired()));
                    if (why != null) assertThat(foeArmed || foeFired || t.events().stream().anyMatch(e -> e.side == foe && "shortcut".equals(e.card))).isTrue();
                }
            }
        }
    }

    @Test
    @DisplayName("규칙 판이 바뀐 판은 결과만 (match 없음, replayable=false)")
    void ruleChanged() {
        User a = adult("r1", "꼬마"), b = child("r2", "콩");
        DuelMatchBook.Recorded r = play(a, b, 99);
        DuelMatch old = matches.save(new DuelMatch("FRIENDLY", a.getId(), b.getId(), null, null, 99, "39",
                r.row().getAInput(), r.row().getBInput(), 1, 7, -3, 12, null, LocalDateTime.now()));
        MatchView v = book.view(old.getId(), b.getId()).orElseThrow();
        assertThat(v.replayable()).isFalse();
        assertThat(v.match()).isNull();
        assertThat(v.won()).isTrue();
        assertThat(v.result().life()).containsExactly(-3, 12);
        assertThat(v.rule()).isEqualTo("39");
    }

    @Test
    @DisplayName("못 나가는 까닭: 끄적이 없음 · 알 · 가방이 덜 참")
    void notReady() {
        assertThat(book.ready(user("n")).need()).isEqualTo("NO_PET");
        User egg = user("e");
        pet(egg, EvolutionStage.EGG, "알");
        assertThat(book.ready(egg).need()).isEqualTo("EGG");
        User half = user("h");
        Tamagotchi p = pet(half, EvolutionStage.ADULT, "반");
        assertThat(book.ready(half).need()).isEqualTo("BAG_NOT_READY");
        bag(half, p, Arrays.asList("border", null, "skB", "shadow", "lastStand"), "allin");
        assertThat(book.ready(half).need()).isEqualTo("BAG_NOT_READY");
        assertThat(book.ready(999_999_999L).need()).isEqualTo("NO_PET");
    }

    @Test
    @DisplayName("판 보기 API: 내 판은 내 기준으로, 남의 판 · 없는 판은 404 MATCH_NOT_FOUND")
    void api() throws Exception {
        User a = adult("p1", "꼬마"), b = child("p2", "콩"), c = user("p3");
        long id = play(a, b, 5150).row().getId();
        mvc.perform(get("/api/duel/match/" + id + "/" + b.getTossUserId()).header("Authorization", "Bearer " + tokens.issue(b.getTossUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matchId").value(id))
                .andExpect(jsonPath("$.kind").value("FRIENDLY"))
                .andExpect(jsonPath("$.you").value(1))
                .andExpect(jsonPath("$.foe.petName").value("꼬마"))
                .andExpect(jsonPath("$.replayable").value(true))
                .andExpect(jsonPath("$.match.sides[0].plan").value(nullValue()))
                .andExpect(jsonPath("$.match.sides[1].plan").value("counter"))
                .andExpect(jsonPath("$.createdAt").isString());
        mvc.perform(get("/api/duel/match/" + id + "/" + c.getTossUserId()).header("Authorization", "Bearer " + tokens.issue(c.getTossUserId())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MATCH_NOT_FOUND"));
        // 남의 tossUserId 로는 403
        mvc.perform(get("/api/duel/match/" + id + "/" + a.getTossUserId()).header("Authorization", "Bearer " + tokens.issue(c.getTossUserId())))
                .andExpect(status().isForbidden());
    }
}
