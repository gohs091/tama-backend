package com.tamagochi.tamagochi.domain.duel.engine;

import com.tamagochi.tamagochi.domain.duel.engine.DuelCore.FormPay;
import com.tamagochi.tamagochi.domain.duel.engine.DuelCore.TurnOpt;
import com.tamagochi.tamagochi.domain.duel.engine.DuelCore.TurnResult;
import com.tamagochi.tamagochi.domain.duel.engine.DuelRules.PlanWeights;

import java.util.ArrayList;
import java.util.List;

/**
 * 끄적이의 두뇌 (프론트 src/duel/dev/duelBrain.ts 를 옮긴 것).
 * 자기 가방과 공개된 것(두 끄적이의 숫자 · 모습 · 하트 · 메모리 · 상태 이상 · 이 듀얼에서 드러난 상대 스티커와 효과)만 보고,
 * 판정 함수를 복사한 상태에 돌려 한 턴을 어림한다. <b>상대 가방은 모른다</b>: {@link #makeView} 가 드러난 스티커만 남긴다.
 * 운(판 번호)은 받지 않고 무작위가 없으며 점수는 처음부터 끝까지 정수다 (점수가 같으면 먼저 나온 것).
 */
public final class DuelBrain {

    private DuelBrain() {}

    /** 두뇌가 보는 것: me 내 번호 · t 턴 · lastL 지난 턴에 진 쪽 · blind 상대의 이번 모습을 모른다 · P [나, 상대](상대는 가린 것) · S 지금 상태(복사본) · unknown 상대의 모르는 주머니 수 */
    record View(int me, int t, int lastL, boolean blind, Fighter[] P, SideState[] S, int unknown) {}

    public record FormPick(int stage, String why) {}

    public record ArmPick(List<String> on, String why, long pwin, int burst) {}

    /** 쪽마다 수를 두는 것 */
    public interface Ctl {
        FormPick form(View view);

        ArmPick arm(View view);
    }

    static PlanWeights planOf(Fighter p) {
        return DuelRules.PLANS.getOrDefault(p.plan() == null || p.plan().isEmpty() ? "allin" : p.plan(), DuelRules.PLANS.get("allin"));
    }

    private static int pct(int x) {
        return x < 0 ? 0 : Math.min(x, 100);
    }

    /** 운을 넣었을 때 위력 a 가 b 를 이길 확률(천분율 정수) */
    static int winProb(long a, long b) {
        if (!(a > 0)) return b > 0 ? 0 : 500;
        if (!(b > 0)) return 1000;
        double num = (double) (a - b) * 25, den = (double) (a + b) * 2;
        if (num <= -den) return 0;
        if (num >= den) return 1000;
        double x = num / den;
        return x < 0 ? (int) Math.round(500 * (1 + x) * (1 + x)) : 1000 - (int) Math.round(500 * (1 - x) * (1 - x));
    }

    /** 몰아 쓸 때인가 (0 ~ 100. 턴이 시작할 때의 하트로) */
    static int burstOf(View view, PlanWeights w) {
        int i = view.me(), a = view.S()[i].life, b = view.S()[1 - i].life, rp = DuelRules.BRAIN_RAMP;
        return Math.max(pct(Math.floorDiv((w.myLow() + rp - a) * 100, rp)), pct(Math.floorDiv((w.oppLow() + rp - b) * 100, rp)));
    }

    private static long roundDiv100(long v) {
        return Math.round(v / 100.0);
    }

    /** 턴이 끝난 상태의 값 (내 쪽에서 본 값. 하트의 1/100, 정수) */
    static long stateValue(View view, PlanWeights w, int burst, SideState[] sx, TurnResult r) {
        int i = view.me(), o = 1 - i;
        SideState me = sx[i], foe = sx[o];
        Fighter p = view.P()[i];
        long memW = w.mem() + roundDiv100((long) (w.memLate() - w.mem()) * burst), useW = roundDiv100((long) w.use() * (100 - burst));
        long v = 100L * (me.life - foe.life);
        if (foe.life <= 0) v += DuelRules.BRAIN_KILL;
        if (me.life <= 0) v -= DuelRules.BRAIN_KILL;
        boolean iLost = r.lost > 0 && r.l == i, iWon = r.lost > 0 && r.w == i;
        v += memW * Math.min(DuelRules.MEM_CAP, me.mem + DuelRules.MEM_INCOME + (iLost ? DuelRules.MEM_LOSE_BONUS : 0));
        v += roundDiv100(memW * DuelRules.BRAIN_KEEP * evoHeartsTo(me.stage, p.evoCost()));
        if (iLost) v += DuelRules.BRAIN_SECOND;
        else if (iWon) v -= DuelRules.BRAIN_SECOND;
        v += (long) DuelRules.BRAIN_POISON * (foe.poison - me.poison) + (long) DuelRules.BRAIN_RUST * (foe.rust - me.rust) + (long) DuelRules.BRAIN_CURSE * (foe.curse - me.curse);
        v -= useW * r.limited[i];
        if (iLost) v -= (long) w.waste() * r.spend[i];
        return v;
    }

    /** 그 모습까지 진화하는 데 드는 메모리 합 */
    static int evoHeartsTo(int stage, int[] cost) {
        int s = 0;
        for (int k = 0; k < stage; k++) s += cost[k];
        return s;
    }

    record Guess(List<String> arms, int w) {}

    /** 상대가 이번 턴에 켤 것의 어림: 아는(드러난) 스티커를 다 켜거나, 아무것도 안 켜거나 */
    static List<Guess> foeGuess(View view) {
        int o = 1 - view.me();
        List<String> known = DuelCore.choices(view.P(), view.S(), o);
        if (known.isEmpty()) return List.of(new Guess(List.of(), 100));
        return List.of(new Guess(known, DuelRules.BRAIN_FOE_ON), new Guess(List.of(), 100 - DuelRules.BRAIN_FOE_ON));
    }

    record Eval(long score, long pwin, long spend) {}

    /** 내가 mine 을 켰을 때의 점수와 이길 확률(십만분율) */
    static Eval evalArms(View view, PlanWeights w, int burst, List<Guess> guess, List<String> mine) {
        int i = view.me(), o = 1 - i;
        long score = 0, pwin = 0, spend = 0;
        for (Guess g : guess) {
            List<List<String>> arms = i == 0 ? List.of(mine, g.arms()) : List.of(g.arms(), mine);
            SideState[] sa = SideState.copy(view.S());
            TurnResult ra = DuelCore.resolveTurn(view.P(), sa, view.t(), 0, arms, new TurnOpt(false, true, i));
            int p = ra.clash ? winProb(ra.pow[i], Math.round(ra.pow[o] * (100 + DuelRules.BRAIN_UNKNOWN * view.unknown()) / 100.0)) : (ra.w == i ? 1000 : 0);
            long v = p > 0 ? p * stateValue(view, w, burst, sa, ra) : 0;
            if (p < 1000) {
                SideState[] sb = SideState.copy(view.S());
                TurnResult rb = DuelCore.resolveTurn(view.P(), sb, view.t(), 0, arms, new TurnOpt(false, true, o));
                v += (1000L - p) * stateValue(view, w, burst, sb, rb);
            }
            score += g.w() * v;
            pwin += (long) g.w() * p;
            spend += (long) g.w() * ra.spend[i];
        }
        return new Eval(score, pwin, spend);
    }

    record Best(List<String> on, long score, long pwin, long spend, Eval none, int opts, int burst) {}

    /** 켤 스티커 고르기: 고를 수 있는 것의 모든 묶음을 놓고 점수가 가장 높은 것 (같으면 묶음 번호가 작은 쪽) */
    static Best bestArms(View view, PlanWeights w) {
        int i = view.me();
        List<String> opts = DuelCore.choices(view.P(), view.S(), i);
        int n = opts.size(), burst = burstOf(view, w);
        List<Guess> guess = foeGuess(view);
        List<String> bestOn = null;
        Eval best = null, none = null;
        for (int mask = 0; mask < (1 << n); mask++) {
            List<String> set = new ArrayList<>();
            int cost = 0;
            for (int k = 0; k < n; k++) {
                if ((mask >> k & 1) != 0) {
                    set.add(opts.get(k));
                    cost += DuelCore.costNow(view.P(), view.S(), i, opts.get(k));
                }
            }
            if (cost > view.S()[i].mem) continue;
            Eval e = evalArms(view, w, burst, guess, set);
            if (mask == 0) none = e;
            if (best == null || e.score() > best.score()) {
                best = e;
                bestOn = set;
            }
        }
        return new Best(bestOn, best.score(), best.pwin(), best.spend(), none, n, burst);
    }

    /** 켤 스티커와 까닭 (pwin 은 십만분율: 50000 = 반반) */
    static ArmPick brainArm(View view) {
        PlanWeights w = planOf(view.P()[view.me()]);
        Best b = bestArms(view, w);
        String why;
        if (b.opts() == 0) why = "none";
        else if (b.on().isEmpty()) why = b.pwin() >= 50000 ? "saveWin" : "saveLose";
        else if (b.burst() >= 50 && w.mem() > w.memLate() && b.on().size() == b.opts() && b.spend() >= 1000) why = "allout";
        else if (b.on().contains("skC") && b.pwin() > b.none().pwin()) why = "guard";
        else if (b.none().pwin() < 50000 && b.pwin() >= 50000) why = "flip";
        else if (b.pwin() >= 50000) why = "press";
        else why = "hope";
        return new ArmPick(b.on(), why, b.pwin(), b.burst());
    }

    /** 나갈 모습과 까닭 */
    static FormPick brainForm(View view) {
        int i = view.me(), o = 1 - i;
        Fighter[] P = view.P();
        PlanWeights w = planOf(P[i]);
        int top = P[i].grown();
        // 상대의 이번 모습: 보이면 그대로. 모르면 첫 턴은 가장 자란 모습일 것(top %)과 나머지를 고르게
        List<int[]> forms = new ArrayList<>();
        if (!view.blind() || view.t() > 0) forms.add(new int[]{view.S()[o].stage, 100});
        else {
            int ot = P[o].grown();
            for (int g = 0; g <= ot; g++) forms.add(new int[]{g, ot == 0 ? 100 : (g == ot ? DuelRules.BRAIN_TOP : (100 - DuelRules.BRAIN_TOP) / ot)});
        }
        int burst = burstOf(view, w);
        long strongW = w.strong() + roundDiv100((long) (w.strongLate() - w.strong()) * burst);
        int bestStage = -1, reach = 0;
        long bestScore = 0, bestEdge = 0;
        for (int f = 0; f <= top; f++) {
            SideState[] s1 = SideState.copy(view.S());
            FormPay pl = DuelCore.applyForm(P, s1, i, f);
            if (pl.stage != f) break;
            DuelCore.fxTick(P, s1, view.t(), i);
            reach = f;
            long sc = 0, edge = 0;
            for (int[] g : forms) {
                SideState[] s2 = SideState.copy(s1);
                if (view.blind() && view.t() == 0) DuelCore.applyForm(P, s2, o, g[0]);
                Best b = bestArms(new View(i, view.t(), view.lastL(), view.blind(), P, s2, view.unknown()), w);
                int r = DuelCore.rel(P[i].types()[f], P[o].types()[s2[o].stage]);
                sc += g[1] * (b.score() + (long) w.match() * r * 100000);
                edge += (long) g[1] * r;
            }
            sc += strongW * f * 10000000L;
            if (bestStage < 0 || sc > bestScore) {
                bestStage = f;
                bestScore = sc;
                bestEdge = edge;
            }
        }
        String why = top == 0 ? "only" : (bestEdge > 50 ? "counter" : (bestStage == top ? "strong" : (reach < top && bestStage == reach ? "short" : "thrift")));
        return new FormPick(bestStage, why);
    }

    /** 두뇌에게 보여 주는 것: 상대의 가방은 이 듀얼에서 드러난 스티커만, 상대의 효과는 드러난 모습의 것만, 상대의 작전은 모른다 */
    static View makeView(Fighter[] P, SideState[] S, int i, int t, int lastL, boolean blind) {
        int o = 1 - i;
        List<String> seenDeck = new ArrayList<>();
        for (String id : P[o].deck()) if (S[o].seen.contains(id)) seenDeck.add(id);
        DuelFx[] seenFx = null;
        if (P[o].fx() != null) {
            seenFx = new DuelFx[3];
            for (int st = 0; st < 3; st++) seenFx[st] = P[o].fx()[st] != null && S[o].fxSeen[st] ? P[o].fx()[st] : null;
        }
        Fighter foe = P[o].masked(seenDeck, seenFx);
        Fighter[] vp = i == 0 ? new Fighter[]{P[0], foe} : new Fighter[]{foe, P[1]};
        return new View(i, t, lastL, blind, vp, SideState.copy(S), P[o].deck().size() - seenDeck.size());
    }

    /** 두뇌 */
    public static final Ctl BRAIN = new Ctl() {
        @Override
        public FormPick form(View view) {
            return brainForm(view);
        }

        @Override
        public ArmPick arm(View view) {
            return brainArm(view);
        }
    };

    /** 시험용: 늘 가장 자란 모습으로, 켤 수 있는 것은 다 켠다 */
    public static final Ctl AUTO = new Ctl() {
        @Override
        public FormPick form(View view) {
            return new FormPick(view.P()[view.me()].grown(), "auto");
        }

        @Override
        public ArmPick arm(View view) {
            return new ArmPick(DuelCore.choices(view.P(), view.S(), view.me()), "auto", 0, 0);
        }
    };
}
