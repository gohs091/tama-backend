package com.tamagochi.tamagochi.domain.duel.engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamagochi.tamagochi.domain.duel.engine.DuelBrain.Board;
import com.tamagochi.tamagochi.domain.duel.engine.DuelBrain.Ctl;
import com.tamagochi.tamagochi.domain.duel.engine.DuelBrain.FormPick;
import com.tamagochi.tamagochi.domain.duel.engine.DuelBrain.View;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 직접 두는 판 (DuelManual): 한 수씩 받아 처음부터 다시 돌리는 판이, 같은 수를 두는 Ctl 로 한 번에 통째로 계산한 판과 같은가.
 * 수는 판 번호 · 턴 · 그 턴의 몇 번째 결정으로 정한 운(정해진 값)으로 고른다: 진화를 몇 번 누를지 · 어느 계책을 켤지 · 넘길지.
 */
class DuelManualTest {

    static final ObjectMapper JSON = new ObjectMapper();
    static final List<JudgePlayer[]> PAIRS = new ArrayList<>();
    static final DuelMatchView.Face FACE = new DuelMatchView.Face("", List.of(DuelMatchView.Look.EMPTY, DuelMatchView.Look.EMPTY, DuelMatchView.Look.EMPTY));

    @BeforeAll
    static void load() throws Exception {
        // 기대값 파일은 크다: 정적 칸(DuelReferenceTest.ref)에 다시 싣지 않고, 쓸 두 쪽만 뽑고 버린다
        JsonNode ref = DuelReferenceTest.readGz("/duel/engine/reference-duels-40.json.gz");
        for (JsonNode c : ref.get("cases")) {
            if (c.get("ctl") != null) continue;
            PAIRS.add(new JudgePlayer[]{DuelReferenceTest.player(c.get("players").get(0)), DuelReferenceTest.player(c.get("players").get(1))});
            if (PAIRS.size() >= 12) break;
        }
    }

    /** 정해진 운: 진화를 더 누를까 (2/3) */
    static boolean evolveMore(int seed, int t, int done) {
        return DuelRandom.roll(seed, t, done, 7, 3) != 0;
    }

    /** 정해진 운: 켤 수 있는 n 장 가운데 몇 번째 (n 이면 넘김) */
    static int choice(int seed, int t, int k, int n) {
        return DuelRandom.roll(seed, t, 100 + k, 8, n + 1);
    }

    /** 같은 운으로 두는 Ctl (통째 계산용) */
    static final class Scripted implements Ctl {
        final int seed;
        final Map<Integer, Integer> decided = new HashMap<>();

        Scripted(int seed) {
            this.seed = seed;
        }

        @Override
        public FormPick form(View view) {
            int t = view.t(), start = view.S()[0].stage, target = start;
            while (target < view.P()[0].grown() && target < 2) {
                SideState[] s = SideState.copy(view.S());
                if (DuelCore.applyForm(view.P(), s, 0, target + 1).stage != target + 1) break;
                if (!evolveMore(seed, t, target - start)) break;
                target++;
            }
            return new FormPick(target, "auto");
        }

        @Override
        public String step(View view, Board board) {
            List<String> opts = DuelBrain.optsNow(view.P(), view.S(), 0, board.seq());
            if (opts.isEmpty()) return null;
            int t = view.t(), k = decided.merge(t, 1, Integer::sum) - 1;
            int c = choice(seed, t, k, opts.size());
            return c == opts.size() ? null : opts.get(c);
        }
    }

    record Played(DuelManual.State end, List<DuelManual.Move> moves, int pauses, long worstNanos) {}

    /** 한 수씩: 멈춘 곳(now)만 보고 같은 운으로 고른다 */
    static Played stepByStep(JudgePlayer a, JudgePlayer b, int seed) {
        List<DuelManual.Move> moves = new ArrayList<>();
        Map<Integer, Integer> evolved = new HashMap<>(), decided = new HashMap<>();
        int pauses = 0;
        long worst = 0;
        long t0 = System.nanoTime();
        DuelManual.State st = DuelManual.play("m", a, b, FACE, FACE, seed, moves);
        worst = Math.max(worst, System.nanoTime() - t0);
        while (!st.done()) {
            assertThat(pauses).isLessThan(500);
            DuelManual.Now now = st.now();
            int t = now.t();
            String ask;
            List<String> can = new ArrayList<>();
            for (DuelManual.Hand h : now.hand()) if (h.can()) can.add(h.card());
            if (now.form()) {
                int done = evolved.getOrDefault(t, 0);
                assertThat(now.evo().can()).isTrue();   // 진화할 수 없으면 묻지 않는다
                if (evolveMore(seed, t, done)) {
                    ask = "EVOLVE";
                    evolved.put(t, done + 1);
                } else if (now.canArm() && !can.isEmpty()) {
                    int k = decided.merge(t, 1, Integer::sum) - 1, c = choice(seed, t, k, can.size());
                    ask = c == can.size() ? "PASS" : can.get(c);   // 계책 · 넘김을 바로 둔다 (그 모습으로 정해진다)
                } else {
                    ask = "STAY";
                }
            } else {
                assertThat(can).isNotEmpty();                    // 켤 게 없으면 묻지 않는다
                int k = decided.merge(t, 1, Integer::sum) - 1, c = choice(seed, t, k, can.size());
                ask = c == can.size() ? "PASS" : can.get(c);
            }
            DuelManual.Move m = DuelManual.accept(now, ask);
            assertThat(m).as("받을 수 있는 수: " + ask).isNotNull();
            moves.add(m);
            long s0 = System.nanoTime();
            st = DuelManual.play("m", a, b, FACE, FACE, seed, moves);
            worst = Math.max(worst, System.nanoTime() - s0);
            pauses++;
        }
        return new Played(st, moves, pauses, worst);
    }

    @Test
    void 한_수씩_둔_판은_같은_수로_통째_계산한_판과_같다() throws Exception {
        int games = 0, pauses = 0;
        long worst = 0;
        for (int k = 0; k < PAIRS.size(); k++) {
            for (int seed : new int[]{11 + k, 977 + k * 31, 40_000 + k}) {
                JudgePlayer a = PAIRS.get(k)[0], b = PAIRS.get(k)[1];
                Played p = stepByStep(a, b, seed);
                DuelMatchView.Match whole = DuelJudge.judgeDuel("m", a, b, FACE, FACE, seed, new Scripted(seed), DuelBrain.BRAIN);
                assertThat(JSON.writeValueAsString(p.end().match())).isEqualTo(JSON.writeValueAsString(whole));
                assertThat(p.end().used()).isEqualTo(p.moves().size());
                // 같은 수 목록이면 몇 번을 다시 돌려도 같은 판 (이어 하기)
                DuelManual.State again = DuelManual.play("m", a, b, FACE, FACE, seed, p.moves());
                assertThat(JSON.writeValueAsString(again.match())).isEqualTo(JSON.writeValueAsString(whole));
                games++;
                pauses += p.pauses();
                worst = Math.max(worst, p.worstNanos());
            }
        }
        System.out.printf("[직접 두기] %d판 · 멈춘 곳 %d번 · 한 번 다시 돌리기 가장 느린 %.1fms%n", games, pauses, worst / 1e6);
        assertThat(pauses).isGreaterThan(games);
    }

    @Test
    void 중간에_멈춘_판은_끝난_턴만_보이고_다시_돌려도_같다() {
        JudgePlayer a = PAIRS.get(0)[0], b = PAIRS.get(0)[1];
        Played p = stepByStep(a, b, 5);
        // 반쯤 둔 곳에서 멈춘 판: 끝난 턴은 끝까지 둔 판의 앞부분과 같다
        List<DuelManual.Move> half = p.moves().subList(0, p.moves().size() / 2);
        DuelManual.State mid = DuelManual.play("m", a, b, FACE, FACE, 5, half);
        assertThat(mid.done()).isFalse();
        assertThat(mid.match().result()).isNull();
        int t = mid.now().t();
        assertThat(mid.match().turns()).hasSize(t);
        for (int i = 0; i < t; i++) {
            assertThat(mid.match().turns().get(i).winner()).isEqualTo(p.end().match().turns().get(i).winner());
            assertThat(mid.match().turns().get(i).steps()).isEqualTo(p.end().match().turns().get(i).steps());
        }
        // 다음 수부터의 일: 내 수(또는 턴 시작)부터 이어진다
        DuelManual.State next = DuelManual.play("m", a, b, FACE, FACE, 5, p.moves().subList(0, half.size() + 1));
        List<DuelManual.Event> ev = next.eventsFrom(half.size());
        assertThat(ev).isNotEmpty();
    }

    @Test
    void 지금_둘_수_없는_수는_받지_않는다() {
        JudgePlayer a = PAIRS.get(1)[0], b = PAIRS.get(1)[1];
        List<DuelManual.Move> moves = new ArrayList<>();
        DuelManual.State st = DuelManual.play("m", a, b, FACE, FACE, 21, moves);
        int checked = 0;
        for (int n = 0; n < 80 && !st.done(); n++) {
            DuelManual.Now now = st.now();
            assertThat(DuelManual.accept(now, "nope")).isNull();
            assertThat(DuelManual.accept(now, "")).isNull();
            for (DuelManual.Hand h : now.hand()) {
                if (!h.can()) {
                    assertThat(DuelManual.accept(now, h.card())).as(h.card() + " " + h.why()).isNull();
                    assertThat(h.why()).isNotNull();
                    checked++;
                }
            }
            if (!now.form()) {
                assertThat(DuelManual.accept(now, "EVOLVE")).isNull();
                assertThat(DuelManual.accept(now, "STAY")).isNull();
            } else if (!now.evo().can()) {
                assertThat(DuelManual.accept(now, "EVOLVE")).isNull();
            }
            String ask = now.form() ? "STAY" : now.hand().stream().filter(DuelManual.Hand::can).map(DuelManual.Hand::card).findFirst().orElse("PASS");
            moves.add(DuelManual.accept(now, ask));
            st = DuelManual.play("m", a, b, FACE, FACE, 21, moves);
        }
        assertThat(checked).isGreaterThan(0);
    }

    @Test
    void 수_저장_꼴() {
        for (DuelManual.Move m : List.of(new DuelManual.Move(3, DuelManual.Kind.ARM, "skA"), new DuelManual.Move(0, DuelManual.Kind.PASS, null),
                new DuelManual.Move(7, DuelManual.Kind.EVOLVE, null), new DuelManual.Move(12, DuelManual.Kind.STAY, null))) {
            assertThat(DuelManual.Move.parse(m.code())).isEqualTo(m);
        }
        assertThat(new DuelManual.Move(1, DuelManual.Kind.STAY, null).sameAs("PASS")).isTrue();
        assertThat(new DuelManual.Move(1, DuelManual.Kind.ARM, "ice").sameAs("roar")).isFalse();
    }
}
