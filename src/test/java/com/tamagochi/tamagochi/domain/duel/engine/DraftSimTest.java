package com.tamagochi.tamagochi.domain.duel.engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.tamagochi.tamagochi.domain.duel.engine.DuelBrain.Board;
import com.tamagochi.tamagochi.domain.duel.engine.DuelBrain.Ctl;
import com.tamagochi.tamagochi.domain.duel.engine.DuelBrain.FormPick;
import com.tamagochi.tamagochi.domain.duel.engine.DuelBrain.View;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.stream.IntStream;

/**
 * 오늘의 드래프트 판 시뮬 (CI 에서는 돌지 않는다: 환경 변수 DRAFT_SIM=판 수 · DRAFT_SIM_OUT=결과 파일).
 * 0번 = 직접 두는 사람을 흉내 낸 정책, 1번 = 두뇌. 두 쪽 가방 · 끄적이는 기대값 파일의 선수들 (작전은 드래프트처럼 allin).
 * 첫 턴(처음 누가 하트를 잃은 턴)을 진 쪽이 판을 이기는 비율 · 하트 차이 · 턴 수 · 턴 플레이어(먼저 켜는 쪽)의 턴 승률 · 모습 차이별 턴 승률.
 */
@EnabledIfEnvironmentVariable(named = "DRAFT_SIM", matches = "\\d+")
class DraftSimTest {

    static final List<JudgePlayer> ADULT = new ArrayList<>(), MIXED = new ArrayList<>();

    static JudgePlayer withPlan(JudgePlayer p, String plan) {
        return new JudgePlayer(p.types(), p.sv(), p.ink(), p.lp(), p.noZero(), p.inkMatch(), p.body(), p.faction(), p.fam(), p.deck(), p.grown(), plan,
                p.evoCost(), p.fx(), p.inkFam(), p.inkRegion());
    }

    static void load() throws Exception {
        if (!MIXED.isEmpty()) return;
        JsonNode ref = DuelReferenceTest.readGz("/duel/engine/reference-duels-40.json.gz");
        for (JsonNode c : ref.get("cases")) {
            if (c.get("ctl") != null) continue;
            for (JsonNode p : c.get("players")) {
                JudgePlayer jp = withPlan(DuelReferenceTest.player(p), "allin");
                MIXED.add(jp);
                if (jp.grown() == null || jp.grown() == 2) ADULT.add(jp);
            }
        }
    }

    static int hash(int s, int k) {
        return DuelRandom.roll(s, k, 3, 17, 1 << 30);
    }

    /** 보이는 것으로 위력 [나, 상대] (운 뺌) */
    static long[] pow(View v, List<DuelCore.Arm> seq) {
        DuelCore.TurnResult r = DuelCore.resolveTurn(v.P(), SideState.copy(v.S()), v.t(), 0,
                List.of(DuelBrain.sideSeq(seq, 0), DuelBrain.sideSeq(seq, 1)), new DuelCore.TurnOpt(false, true, -1, seq));
        return r.clash && r.pow != null ? new long[]{r.pow[0], r.pow[1]} : null;
    }

    /** 욕심 정책: 진화할 수 있으면 끝까지, 켜면 (내 위력 - 상대 위력)이 가장 오르는 것, 오르는 게 없으면 넘김 */
    static final Ctl GREEDY = new Ctl() {
        @Override
        public FormPick form(View view) {
            int i = view.me(), target = view.S()[i].stage;
            while (target < view.P()[i].grown() && target < 2) {
                SideState[] s = SideState.copy(view.S());
                if (DuelCore.applyForm(view.P(), s, i, target + 1).stage != target + 1) break;
                target++;
            }
            return new FormPick(target, "auto");
        }

        @Override
        public String step(View view, Board board) {
            int i = view.me(), o = 1 - i;
            List<String> opts = DuelBrain.optsNow(view.P(), view.S(), i, board.seq());
            if (opts.isEmpty()) return null;
            long[] cur = pow(view, board.seq());
            long base = cur == null ? 0 : cur[i] - cur[o];
            String best = null;
            long bestGain = 0;
            for (String c : opts) {
                List<DuelCore.Arm> w = new ArrayList<>(board.seq());
                w.add(new DuelCore.Arm(i, c));
                long[] p = pow(view, w);
                long g = (p == null ? 0 : p[i] - p[o]) - base;
                if (g > bestGain) {
                    bestGain = g;
                    best = c;
                }
            }
            return best;
        }
    };

    record Cfg(String name, Ctl human, String humanPlan, String brainPlan, DuelTune tune, boolean adult) {}

    static String run(Cfg cfg, int n) {
        // 0 판 · 1 사람 이김 · 2 첫 턴 사람 짐 · 3 그중 사람 이김 · 4 첫 턴 두뇌 짐 · 5 그중 두뇌 이김 · 6 완봉(이긴 쪽 하트 그대로)
        // 7 턴 합 · 8 하트 차 합 · 9 판정 턴 · 10 턴 플레이어 이김 · 11 같은 모습에서 판정 · 12 그중 턴 플레이어 이김
        // 13 모습이 다른 판정 · 14 그중 높은 모습 이김 · 15 지난 턴 이긴 쪽이 또 이김 · 16 지난 턴 승패가 있던 판정
        // 17 첫 턴 사람 짐 완봉 · 18 첫 턴 두뇌 짐 완봉 · 19 이긴 쪽 모습이 높은 판정(턴 플레이어 아님) …
        // 20 하트차 0~20 · 21 21~50 · 22 51~99 · 23 100
        AtomicLongArray a = new AtomicLongArray(28);
        boolean mirror = System.getenv("DRAFT_SIM_MIRROR") != null;
        List<JudgePlayer> pool = cfg.adult() ? ADULT : MIXED;
        IntStream.range(0, n).parallel().forEach(s -> {
            JudgePlayer p0 = pool.get(hash(s, 1) % pool.size()), p1 = mirror ? p0 : pool.get(hash(s, 2) % pool.size());
            DuelRaw.Duel d = DuelJudge.duel(withPlan(p0, cfg.humanPlan()), withPlan(p1, cfg.brainPlan()), 1000 + s, cfg.human(), DuelBrain.BRAIN, cfg.tune());
            a.incrementAndGet(0);
            if (d.win() == 0) a.incrementAndGet(1);
            int first = -1, prevW = -1;
            for (DuelRaw.Turn t : d.log()) {
                if (t.lost() <= 0 || t.w() < 0) {
                    prevW = -1;
                    continue;
                }
                if (first < 0) first = 1 - t.w();
                a.incrementAndGet(9);
                Integer lead = t.lead();
                if (lead != null && lead == t.w()) a.incrementAndGet(10);
                if (t.t() == 0 && lead != null) {
                    a.incrementAndGet(24);
                    if (lead == t.w()) a.incrementAndGet(25);
                }
                if (t.st() != null) {
                    if (t.st()[0] == t.st()[1]) {
                        a.incrementAndGet(11);
                        if (lead != null && lead == t.w()) a.incrementAndGet(12);
                    } else {
                        a.incrementAndGet(13);
                        int hi = t.st()[0] > t.st()[1] ? 0 : 1;
                        if (hi == t.w()) a.incrementAndGet(14);
                    }
                }
                if (prevW >= 0) {
                    a.incrementAndGet(16);
                    if (prevW == t.w()) a.incrementAndGet(15);
                }
                prevW = t.w();
            }
            int wl = d.life()[d.win()];
            boolean shut = wl >= DuelRules.START_LIFE;
            if (shut) a.incrementAndGet(6);
            if (first == 0) {
                a.incrementAndGet(2);
                if (d.win() == 0) a.incrementAndGet(3);
                if (shut) a.incrementAndGet(17);
            } else if (first == 1) {
                a.incrementAndGet(4);
                if (d.win() == 1) a.incrementAndGet(5);
                if (shut) a.incrementAndGet(18);
            }
            a.addAndGet(7, d.turns());
            int diff = Math.min(100, Math.abs(Math.max(0, d.life()[0]) - Math.max(0, d.life()[1])));
            a.addAndGet(8, diff);
            a.incrementAndGet(diff <= 20 ? 20 : diff <= 50 ? 21 : diff < 100 ? 22 : 23);
        });
        double N = a.get(0);
        return String.format(Locale.ROOT,
                "%-34s n=%d 사람승 %.1f%% | 첫턴 진 쪽 역전 %.1f%% (사람 첫턴패→사람승 %.1f%% [%d] · 두뇌 첫턴패→두뇌승 %.1f%% [%d]) | 완봉 %.1f%% (사람첫패 %.1f · 두뇌첫패 %.1f) | 하트차 ≤20 %.0f · ≤50 %.0f · <100 %.0f · 100 %.0f%% | 턴 %.1f | 턴플레이어 턴승 %.1f%% (같은 모습 %.1f%%) · 높은 모습 턴승 %.1f%% · 지난 승자 또 이김 %.1f%%",
                cfg.name(), (long) N, 100 * a.get(1) / N,
                100.0 * (a.get(3) + a.get(5)) / Math.max(1, a.get(2) + a.get(4)), 100.0 * a.get(3) / Math.max(1, a.get(2)), a.get(2),
                100.0 * a.get(5) / Math.max(1, a.get(4)), a.get(4),
                100 * a.get(6) / N, 100.0 * a.get(17) / Math.max(1, a.get(2)), 100.0 * a.get(18) / Math.max(1, a.get(4)),
                100 * a.get(20) / N, 100 * a.get(21) / N, 100 * a.get(22) / N, 100 * a.get(23) / N,
                a.get(7) / N, 100.0 * a.get(10) / Math.max(1, a.get(9)), 100.0 * a.get(12) / Math.max(1, a.get(11)),
                100.0 * a.get(14) / Math.max(1, a.get(13)), 100.0 * a.get(15) / Math.max(1, a.get(16)))
                + String.format(Locale.ROOT, " | 1턴 먼저 켠 쪽 턴승 %.1f%% [%d]%s", 100.0 * a.get(25) / Math.max(1, a.get(24)), a.get(24), mirror ? " (같은 선수끼리)" : "");
    }

    static List<Cfg> configs() {
        List<Cfg> out = new ArrayList<>();
        String set = System.getenv().getOrDefault("DRAFT_SIM_SET", "base");
        List<DuelTune> tunes = new ArrayList<>();
        List<String> brains = new ArrayList<>();
        for (String x : System.getenv().getOrDefault("DRAFT_SIM_TUNES", "100/0/0/0/0").split(";")) {
            String[] v = x.split("/");
            tunes.add(new DuelTune(Integer.parseInt(v[0]), Integer.parseInt(v[1]), Integer.parseInt(v[2]), v[3].equals("1"), Integer.parseInt(v[4]), v.length > 5 && v[5].equals("1")));
        }
        brains.addAll(List.of(System.getenv().getOrDefault("DRAFT_SIM_BRAINS", "allin").split(";")));
        String good = System.getenv().getOrDefault("DRAFT_SIM_GOOD", "allin");
        boolean[] adults = set.equals("adult") ? new boolean[]{true} : new boolean[]{true, false};
        for (DuelTune tune : tunes) for (String brain : brains) for (boolean adult : adults) {
            String tag = (adult ? "완성작 " : "섞음 ") + tune(tune) + " 두뇌=" + brain;
            out.add(new Cfg(tag + " · 욕심", GREEDY, "allin", brain, tune, adult));
            out.add(new Cfg(tag + " · 잘둠(" + good + ")", DuelBrain.BRAIN, good, brain, tune, adult));
        }
        return out;
    }

    static String tune(DuelTune t) {
        return t.none() ? "지금" : (t.slotLock() ? "칸닫힘" : "") + (t.maxArms() > 0 ? "·" + t.maxArms() + "장" : "") + (t.rebuyPct() != 100 ? "·재진화" + t.rebuyPct() + "%" : "") + (t.loseMem() > 0 ? "·진쪽심+" + t.loseMem() : "") + (t.freeSteps() > 0 ? "·무료" + t.freeSteps() : "") + (t.freeEvo() ? "·진화0" : "");
    }

    @Test
    void sim() throws Exception {
        load();
        int n = Integer.parseInt(System.getenv("DRAFT_SIM"));
        StringBuilder sb = new StringBuilder();
        for (Cfg c : configs()) {
            long t0 = System.currentTimeMillis();
            String line = run(c, n) + String.format(Locale.ROOT, " | %.0fs", (System.currentTimeMillis() - t0) / 1000.0);
            sb.append(line).append('\n');
            Files.writeString(Path.of(System.getenv().getOrDefault("DRAFT_SIM_OUT", "draft-sim.txt")), sb.toString());
        }
    }
}
