package com.tamagochi.tamagochi.service.draft;

import com.tamagochi.tamagochi.domain.draft.DraftGame;
import com.tamagochi.tamagochi.domain.draft.DraftRules;
import com.tamagochi.tamagochi.domain.draft.DraftRun;
import com.tamagochi.tamagochi.domain.duel.engine.DuelManual;
import com.tamagochi.tamagochi.domain.sticker.StickerTier;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.draft.DraftGameRepository;
import com.tamagochi.tamagochi.repository.draft.DraftRunRepository;
import com.tamagochi.tamagochi.repository.point.PointWalletRepository;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
import com.tamagochi.tamagochi.service.draft.DraftViews.*;
import com.tamagochi.tamagochi.service.duel.DuelInput;
import com.tamagochi.tamagochi.service.duel.DuelPvpTestSupport;
import com.tamagochi.tamagochi.service.economy.EconomyTestClock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 오늘의 드래프트 (진짜 DB, 시계를 옮긴다): 고르기 검증 · 다섯째에 저장본 · 같은 가방 안 만나기 · 한 수씩 두기 · 이어 하기 · 같은 수 다시 ·
 * 5승 또는 2패에서 끝 · 상대 쪽 기록은 그대로 · 상대 없으면 NO_FOE · 최근 며칠로 넓히기 · 보상 한 번 · API.
 * 테스트마다 서로 멀리 떨어진 날을 써서 상대 풀이 섞이지 않게 한다. 스프링 문맥은 듀얼 테스트(DuelPvpTestSupport)와 같이 쓴다.
 */
class DraftServiceTest extends DuelPvpTestSupport {

    @Autowired DraftService service;
    @Autowired DraftRules rules;
    @Autowired DraftRunRepository runs;
    @Autowired DraftGameRepository games;
    @Autowired PointWalletRepository wallets;
    @Autowired MockMvc mvc;
    @Autowired AuthTokenService tokens;

    private final EconomyTestClock clock = new EconomyTestClock();
    private Clock before;

    @BeforeEach
    void useTestClock() {
        before = service.clock();
        service.useClock(clock);
    }

    @AfterEach
    void restoreClock() {
        service.useClock(before);
    }

    /** 런을 열고 늘 첫 장을 골라 가방을 마친 사람 */
    private User drafted(String tag) {
        User u = adult(tag, "끄" + tag);
        Run r = service.start(u);
        while (r.offer() != null) r = service.pick(u, r.runId(), r.offer().n(), r.offer().cards().get(0));
        assertThat(r.status()).isEqualTo("READY");
        return u;
    }

    /** 내 수: 모습은 그대로, 켤 수 있는 첫 장, 없으면 넘김 */
    private static String simple(DuelManual.Now now) {
        if (now.form()) return "STAY";
        for (DuelManual.Hand h : now.hand()) if (h.can()) return h.card();
        return "PASS";
    }

    private Game playOut(User u, Game g) {
        int n = 0;
        while (!g.done()) {
            assertThat(n++).isLessThan(400);
            g = service.move(u, g.gameId(), g.k(), simple(g.now()));
        }
        return g;
    }

    @Test
    @DisplayName("세 장은 서버가 낸다: 같은 등급 · 몸에 맞음 · 다시 물어도 같음, 5번째는 R 이상. 낸 것이 아니면 400, 칸이 어긋나면 409, 같은 칸 같은 장은 같은 답")
    void picks() {
        clock.setKst("2027-01-05T10:00:00");
        User u = adult("p1", "꼬마");
        Today t0 = service.today(u);
        assertThat(t0.canPlay()).isTrue();
        assertThat(t0.runsLeft()).isEqualTo(1);
        assertThat(t0.run()).isNull();
        assertThat(t0.rule().rewards()).hasSize(rules.maxWins() + 1);

        Run r = service.start(u);
        assertThat(service.start(u).runId()).isEqualTo(r.runId());   // 열린 런이 있으면 그것
        assertThat(r.status()).isEqualTo("PICKING");
        assertThat(r.day()).isEqualTo(LocalDate.of(2027, 1, 5));
        DraftRun row = runs.findById(r.runId()).orElseThrow();
        for (int n = 0; n < rules.picks(); n++) {
            Offer o = r.offer();
            assertThat(o.n()).isEqualTo(n);
            assertThat(o.cards()).hasSize(3).doesNotHaveDuplicates();
            for (String c : o.cards()) assertThat(r.picks()).doesNotContain(c);
            for (String c : o.cards()) assertThat(rules.tierOf(c)).isEqualTo(StickerTier.valueOf(o.tier()));
            if (n == rules.picks() - 1) assertThat(o.tier()).isIn("SHINY", "RAINBOW");
            // 같은 것을 다시 물으면 같은 세 장
            assertThat(rules.offer(row.getSeed(), n, row.getBody(), r.picks()).cards()).isEqualTo(o.cards());
            String notOffered = rules.offer(row.getSeed(), n, row.getBody(), r.picks()).cards().contains("skA") ? "nope" : "skA";
            int nn = n;
            Run cur = r;
            assertThatThrownBy(() -> service.pick(u, cur.runId(), nn, notOffered)).isInstanceOf(CodedException.class)
                    .hasFieldOrPropertyWithValue("code", "NOT_OFFERED");
            assertThatThrownBy(() -> service.pick(u, cur.runId(), nn + 1, o.cards().get(0))).isInstanceOf(DraftConflict.class)
                    .hasFieldOrPropertyWithValue("code", "PICK_MISMATCH");
            String card = o.cards().get(n % 3);
            r = service.pick(u, r.runId(), n, card);
            assertThat(service.pick(u, r.runId(), n, card).picks()).isEqualTo(r.picks());   // 같은 칸 같은 장 = 같은 답
            Run cur2 = r;
            String other = o.cards().get((n + 1) % 3);
            assertThatThrownBy(() -> service.pick(u, cur2.runId(), nn, other)).isInstanceOf(DraftConflict.class)
                    .hasFieldOrPropertyWithValue("code", "PICK_MISMATCH");
        }
        assertThat(r.picks()).hasSize(5);
        assertThat(r.offer()).isNull();
        assertThat(r.status()).isEqualTo("READY");
        DraftRun done = runs.findById(r.runId()).orElseThrow();
        assertThat(done.getBagDoneAt()).isNotNull();
        DuelInput bag = DraftService.read(done.getBagInput());
        assertThat(bag.player().deck()).isEqualTo(r.picks());
        assertThat(bag.grown()).isEqualTo(2);

        // 하루 한 런: 열린 런이 있으면 canPlay=false, 끝나야 다음 날 다시
        assertThat(service.today(u).canPlay()).isFalse();
        assertThat(service.today(u).run().runId()).isEqualTo(r.runId());

        // 알이면 못 연다
        User egg = user("p2");
        pet(egg, EvolutionStage.EGG, "알");
        assertThat(service.today(egg).why()).isEqualTo("EGG");
        assertThatThrownBy(() -> service.start(egg)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "EGG");
        // 다른 사람의 런은 못 건드린다
        Run mine = r;
        assertThatThrownBy(() -> service.pick(egg, mine.runId(), 0, "skA")).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "NOT_FOUND");
    }

    @Test
    @DisplayName("한 런을 끝까지: 같은 가방을 두 번 안 만나고, 5승 또는 2패에서 끝나고, 상대 런의 승패는 그대로, 보상은 한 번만")
    void wholeRun() {
        clock.setKst("2027-02-10T09:00:00");
        List<User> others = new ArrayList<>();
        for (int i = 0; i < 7; i++) others.add(drafted("w" + i));
        List<Long> otherRuns = new ArrayList<>();
        for (User o : others) otherRuns.add(service.today(o).run().runId());
        clock.plusSeconds(600);
        User me = drafted("wme");
        Run run = service.today(me).run();
        Set<Long> met = new HashSet<>();
        int played = 0;
        while (!"DONE".equals(run.status())) {
            Game g = service.game(me, run.runId());
            assertThat(g.foe().nickname()).isNotBlank();
            assertThat(g.foe().looks()).hasSize(3);
            assertThat(g.match().sides().get(1).plan()).isNull();   // 상대 가방은 가림
            DraftGame row = games.findById(g.gameId()).orElseThrow();
            assertThat(met.add(row.getFoeRunId())).as("같은 가방을 두 번 만남").isTrue();
            assertThat(otherRuns).contains(row.getFoeRunId());
            assertThat(service.game(me, run.runId()).gameId()).isEqualTo(g.gameId());   // 열린 판이 있으면 그것
            Game end = playOut(me, g);
            assertThat(end.won()).isNotNull();
            assertThat(end.match().result()).isNotNull();
            assertThat(end.now()).isNull();
            assertThat(end.events().get(end.events().size() - 1).kind()).isEqualTo("END");
            run = end.run();
            played++;
        }
        assertThat(run.wins() == rules.maxWins() || run.losses() == rules.maxLosses()).isTrue();
        assertThat(run.record()).hasSize(played);
        assertThat(run.reward()).isNotNull();
        assertThat(run.reward().ink()).isEqualTo(rules.reward(run.wins()).ink());
        assertThat(run.reward().claimed()).isFalse();
        Run doneRun = run;
        assertThatThrownBy(() -> service.game(me, doneRun.runId())).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "RUN_DONE");
        // 상대 런의 승패는 그대로
        for (Long id : otherRuns) {
            DraftRun o = runs.findById(id).orElseThrow();
            assertThat(o.getWins()).isZero();
            assertThat(o.getLosses()).isZero();
        }
        // 보상: 한 번만
        int ink0 = wallets.findByUserId(me.getId()).orElseThrow().getBalance();
        int red0 = wallets.findByUserId(me.getId()).orElseThrow().redInkBalance();
        RewardResult r1 = service.reward(me, run.runId(), "req-1");
        assertThat(r1.already()).isFalse();
        assertThat(service.reward(me, run.runId(), "req-1").already()).isFalse();   // 같은 요청 = 같은 답
        assertThat(service.reward(me, run.runId(), "req-2").already()).isTrue();
        assertThat(wallets.findByUserId(me.getId()).orElseThrow().getBalance()).isEqualTo(ink0 + r1.ink());
        assertThat(wallets.findByUserId(me.getId()).orElseThrow().redInkBalance()).isEqualTo(red0 + r1.redInk());
        assertThat(service.today(me).run().reward().claimed()).isTrue();
        // 끝난 뒤 오늘은 더 못 연다 (무료 1런)
        Today t = service.today(me);
        assertThat(t.canPlay()).isFalse();
        assertThat(t.why()).isEqualTo("NO_RUNS_LEFT");
        assertThatThrownBy(() -> service.start(me)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "NO_RUNS_LEFT");
        // 다음 날: 새 런, 어제 런은 last
        clock.plusDays(1);
        Today next = service.today(me);
        assertThat(next.canPlay()).isTrue();
        assertThat(next.run()).isNull();
        assertThat(next.last().wins()).isEqualTo(run.wins());
    }

    @Test
    @DisplayName("한 수씩 · 이어 하기: 판 보기는 마지막 수의 답과 같고, 같은 k 다시 = 같은 답, 다른 수면 409, 못 두는 수는 400. 끝난 판은 저장한 수로 다시 돌려도 같다")
    void stepAndResume() {
        clock.setKst("2027-03-15T09:00:00");
        User foe = drafted("s1");
        clock.plusSeconds(60);
        User me = drafted("s2");
        Run run = service.today(me).run();
        Game g = service.game(me, run.runId());
        assertThat(g.k()).isZero();
        assertThat(g.now()).isNotNull();
        assertThat(g.run().status()).isEqualTo("PLAYING");
        int k = 0;
        while (!g.done() && k < 6) {
            DuelManual.Now now = g.now();
            // 못 두는 수
            Game cur = g;
            assertThatThrownBy(() -> service.move(me, cur.gameId(), cur.k(), "nope")).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "BAD_MOVE");
            if (!now.form()) {
                assertThatThrownBy(() -> service.move(me, cur.gameId(), cur.k(), "EVOLVE")).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "BAD_MOVE");
            }
            for (DuelManual.Hand h : now.hand()) {
                if (!h.can()) {
                    assertThatThrownBy(() -> service.move(me, cur.gameId(), cur.k(), h.card())).isInstanceOf(CodedException.class)
                            .hasFieldOrPropertyWithValue("code", "BAD_MOVE");
                }
            }
            assertThatThrownBy(() -> service.move(me, cur.gameId(), cur.k() + 1, "PASS")).isInstanceOf(DraftConflict.class)
                    .hasFieldOrPropertyWithValue("code", "MOVE_MISMATCH");
            String mv = simple(now);
            Game next = service.move(me, g.gameId(), g.k(), mv);
            assertThat(next.k()).isEqualTo(g.k() + 1);
            assertThat(next.events()).isNotEmpty();
            // 같은 k 를 다시 보내면 같은 답 (두 번 켜지지 않는다)
            Game again = service.move(me, g.gameId(), g.k(), mv);
            assertThat(again.k()).isEqualTo(next.k());
            assertThat(again.events().size()).isEqualTo(next.events().size());
            // 앱을 껐다 켰다: 판 보기 = 마지막 수의 답
            Game view = service.view(me, g.gameId());
            assertThat(view.k()).isEqualTo(next.k());
            assertThat(view.done()).isEqualTo(next.done());
            if (!next.done()) {
                assertThat(view.now().t()).isEqualTo(next.now().t());
                assertThat(view.now().seq().size()).isEqualTo(next.now().seq().size());
                assertThat(view.match().turns()).hasSize(next.match().turns().size());
            }
            assertThat(view.events().size()).isEqualTo(next.events().size());
            g = next;
            k++;
        }
        // 이미 둔 k 에 다른 수
        Game cur = g;
        String other = "STAY";
        DraftGame row = games.findById(g.gameId()).orElseThrow();
        DuelManual.Move first = DuelManual.Move.parse(row.moveCodes().get(0));
        if (first.sameAs(other)) other = "nope";
        String o2 = other;
        assertThatThrownBy(() -> service.move(me, cur.gameId(), 0, o2)).isInstanceOf(DraftConflict.class).hasFieldOrPropertyWithValue("code", "MOVE_MISMATCH");

        Game end = playOut(me, g);
        DraftGame done = games.findById(end.gameId()).orElseThrow();
        assertThat(done.getStatus()).isEqualTo(DraftGame.DONE);
        assertThat(done.getWinner()).isEqualTo(end.won() ? 0 : 1);
        assertThat(done.getTurns()).isEqualTo(end.match().result().turns());
        // 저장한 수로 다시 돌린 판 = 끝난 판
        Game replay = service.view(me, end.gameId());
        assertThat(replay.done()).isTrue();
        assertThat(replay.match().result().winner()).isEqualTo(end.match().result().winner());
        assertThat(replay.match().turns()).hasSize(end.match().turns().size());
        Game fin = end;
        assertThatThrownBy(() -> service.move(me, fin.gameId(), fin.k(), "PASS")).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "GAME_DONE");
        // 상대 쪽 기록은 그대로
        assertThat(service.today(foe).run().wins()).isZero();
        assertThat(service.today(foe).run().losses()).isZero();
    }

    @Test
    @DisplayName("상대 풀: 오늘이 비면 최근 며칠까지 넓히고, 그보다 오래된 것 · 나 자신은 안 나온다. 없으면 409 NO_FOE")
    void foePool() {
        clock.setKst("2027-04-01T09:00:00");
        drafted("f-old");                       // 4/1: 넓혀도 닿지 않는 날 (4/6 기준 lookback 3일 밖)
        clock.setKst("2027-04-04T09:00:00");
        User near = drafted("f-near");          // 4/4: 4/6 기준 이틀 전
        clock.setKst("2027-04-06T09:00:00");
        User me = drafted("f-me");
        Run run = service.today(me).run();
        Game g = service.game(me, run.runId());
        assertThat(games.findById(g.gameId()).orElseThrow().getFoeUserId()).isEqualTo(near.getId());
        playOut(me, g);
        Run after = service.today(me).run();
        assertThatThrownBy(() -> service.game(me, after.runId())).isInstanceOf(DraftConflict.class).hasFieldOrPropertyWithValue("code", "NO_FOE");
    }

    @Test
    @DisplayName("API: 오늘 · 열기 · 고르기 · 판 · 한 수 · 409 는 지금 상태와 함께")
    void api() throws Exception {
        clock.setKst("2027-05-20T09:00:00");
        drafted("a1");
        clock.plusSeconds(60);
        User me = adult("a2", "꼬마");
        String bearer = "Bearer " + tokens.issue(me.getTossUserId());
        mvc.perform(get("/api/duel/draft/today/" + me.getTossUserId()).header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.canPlay").value(true)).andExpect(jsonPath("$.rule.maxWins").value(5));
        mvc.perform(post("/api/duel/draft/start").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tossUserId\":\"" + me.getTossUserId() + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PICKING")).andExpect(jsonPath("$.offer.n").value(0));
        Run r = service.today(me).run();
        mvc.perform(post("/api/duel/draft/pick").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tossUserId\":\"" + me.getTossUserId() + "\",\"runId\":" + r.runId() + ",\"n\":3,\"card\":\"skA\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PICK_MISMATCH")).andExpect(jsonPath("$.run.offer.n").value(0));
        while (r.offer() != null) r = service.pick(me, r.runId(), r.offer().n(), r.offer().cards().get(0));
        String gameJson = mvc.perform(post("/api/duel/draft/game").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tossUserId\":\"" + me.getTossUserId() + "\",\"runId\":" + r.runId() + "}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.k").value(0)).andExpect(jsonPath("$.now.hand.length()").value(5))
                .andExpect(jsonPath("$.match.sides[0].deck[0].card").exists())
                .andReturn().getResponse().getContentAsString();
        assertThat(gameJson).doesNotContain("\"seed\"");
        Game g = service.today(me).run().gameId() == null ? null : service.view(me, service.today(me).run().gameId());
        assertThat(g).isNotNull();
        String mv = simple(g.now());
        mvc.perform(post("/api/duel/draft/move").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tossUserId\":\"" + me.getTossUserId() + "\",\"gameId\":" + g.gameId() + ",\"k\":0,\"move\":\"" + mv + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.k").value(1));
        mvc.perform(post("/api/duel/draft/move").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tossUserId\":\"" + me.getTossUserId() + "\",\"gameId\":" + g.gameId() + ",\"k\":5,\"move\":\"PASS\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MOVE_MISMATCH")).andExpect(jsonPath("$.game.k").value(1));
        mvc.perform(get("/api/duel/draft/game/" + g.gameId() + "/" + me.getTossUserId()).header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.k").value(1));
        // 남의 판은 못 본다
        User other = adult("a3", "남");
        mvc.perform(get("/api/duel/draft/game/" + g.gameId() + "/" + other.getTossUserId()).header("Authorization", "Bearer " + tokens.issue(other.getTossUserId())))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }
}
