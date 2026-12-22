package com.tamagochi.tamagochi.domain.duel.engine;

import com.tamagochi.tamagochi.domain.duel.engine.DuelCore.FormPay;
import com.tamagochi.tamagochi.domain.duel.engine.DuelCore.TurnOpt;
import com.tamagochi.tamagochi.domain.duel.engine.DuelCore.TurnResult;
import com.tamagochi.tamagochi.domain.duel.engine.DuelRules.PlanWeights;

import java.util.ArrayList;
import java.util.List;

public final class DuelBrain {

    private DuelBrain() {}

    record View(int me, int t, int lastL, boolean blind, Fighter[] P, SideState[] S, int unknown) {}

    public record FormPick(int stage, String why) {}

    public record ArmPick(List<String> on, String why, long pwin, int burst) {}

    public interface Ctl {
        FormPick form(View view);

        String step(View view, Board board);

        default ArmPick why(View view, List<DuelCore.Arm> seq, int nOpts) {
            return null;
        }

        default void armStart(int t, int lead, List<DuelEvent> startEvents) {
        }
    }

    static PlanWeights planOf(Fighter p) {
        return DuelRules.PLANS.getOrDefault(p.plan() == null || p.plan().isEmpty() ? "allin" : p.plan(), DuelRules.PLANS.get("allin"));
    }

    private static int pct(int x) {
        return x < 0 ? 0 : Math.min(x, 100);
    }

    static int winProb(long a, long b) {
        if (!(a > 0)) return b > 0 ? 0 : 500;
        if (!(b > 0)) return 1000;
        double num = (double) (a - b) * 25, den = (double) (a + b) * 2;
        if (num <= -den) return 0;
        if (num >= den) return 1000;
        double x = num / den;
        return x < 0 ? (int) Math.round(500 * (1 + x) * (1 + x)) : 1000 - (int) Math.round(500 * (1 - x) * (1 - x));
    }

    static int burstOf(View view, PlanWeights w) {
        int i = view.me(), a = view.S()[i].life, b = view.S()[1 - i].life, rp = DuelRules.BRAIN_RAMP;
        return Math.max(pct(Math.floorDiv((w.myLow() + rp - a) * 100, rp)), pct(Math.floorDiv((w.oppLow() + rp - b) * 100, rp)));
    }

    private static long roundDiv100(long v) {
        return Math.round(v / 100.0);
    }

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
        if (!me.tune.freeEvo()) v += roundDiv100(memW * DuelRules.BRAIN_KEEP * evoHeartsTo(me.stage, p.evoCost()));
        if (iLost) v += DuelRules.BRAIN_SECOND;
        else if (iWon) v -= DuelRules.BRAIN_SECOND;
        v += (long) DuelRules.BRAIN_POISON * (foe.poison - me.poison) + (long) DuelRules.BRAIN_RUST * (foe.rust - me.rust) + (long) DuelRules.BRAIN_CURSE * (foe.curse - me.curse);
        v -= useW * r.limited[i];
        if (iLost) v -= (long) w.waste() * r.spend[i];
        return v;
    }

    static int evoHeartsTo(int stage, int[] cost) {
        int s = 0;
        for (int k = 0; k < stage; k++) s += cost[k];
        return s;
    }

    record Guess(List<String> arms, int w) {}

    static List<Guess> foeGuess(View view) {
        int o = 1 - view.me();
        List<String> known = DuelCore.choices(view.P(), view.S(), o);
        int room = DuelCore.armRoom(view.P(), view.S(), o);
        if (known.size() > room) known = known.subList(0, room);
        if (known.isEmpty()) return List.of(new Guess(List.of(), 100));
        return List.of(new Guess(known, DuelRules.BRAIN_FOE_ON), new Guess(List.of(), 100 - DuelRules.BRAIN_FOE_ON));
    }

    record Eval(long score, long pwin, long spend) {}

    static Eval evalArms(View view, PlanWeights w, int burst, List<Guess> guess, List<String> mine) {
        int i = view.me(), o = 1 - i;
        long score = 0, pwin = 0, spend = 0;
        for (Guess g : guess) {
            List<List<String>> arms = i == 0 ? List.of(mine, g.arms()) : List.of(g.arms(), mine);
            SideState[] sa = SideState.copy(view.S());
            TurnResult ra = DuelCore.resolveTurn(view.P(), sa, view.t(), 0, arms, new TurnOpt(false, true, i, null));
            int p = ra.clash ? winProb(ra.pow[i], Math.round(ra.pow[o] * (100 + DuelRules.BRAIN_UNKNOWN * view.unknown()) / 100.0)) : (ra.w == i ? 1000 : 0);
            long v = p > 0 ? p * stateValue(view, w, burst, sa, ra) : 0;
            if (p < 1000) {
                SideState[] sb = SideState.copy(view.S());
                TurnResult rb = DuelCore.resolveTurn(view.P(), sb, view.t(), 0, arms, new TurnOpt(false, true, o, null));
                v += (1000L - p) * stateValue(view, w, burst, sb, rb);
            }
            score += g.w() * v;
            pwin += (long) g.w() * p;
            spend += (long) g.w() * ra.spend[i];
        }
        return new Eval(score, pwin, spend);
    }

    record Best(List<String> on, long score, long pwin, long spend, Eval none, int opts, int burst) {}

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
            if (cost > view.S()[i].mem || set.size() > DuelCore.armRoom(view.P(), view.S(), i)) continue;
            Eval e = evalArms(view, w, burst, guess, set);
            if (mask == 0) none = e;
            if (best == null || e.score() > best.score()) {
                best = e;
                bestOn = set;
            }
        }
        return new Best(bestOn, best.score(), best.pwin(), best.spend(), none, n, burst);
    }

    static FormPick brainForm(View view) {
        int i = view.me(), o = 1 - i;
        Fighter[] P = view.P();
        PlanWeights w = planOf(P[i]);
        int top = P[i].grown();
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
            if (!view.S()[i].tune.slotLock()) sc += strongW * f * 10000000L;
            if (bestStage < 0 || sc > bestScore) {
                bestStage = f;
                bestScore = sc;
                bestEdge = edge;
            }
        }
        String why = top == 0 ? "only" : (bestEdge > 50 ? "counter" : (bestStage == top ? "strong" : (reach < top && bestStage == reach ? "short" : "thrift")));
        return new FormPick(bestStage, why);
    }

    static View makeView(Fighter[] P, SideState[] S, int i, int t, int lastL, boolean blind, List<DuelCore.Arm> seq) {
        int o = 1 - i;
        List<String> seenDeck = new ArrayList<>();
        for (String id : P[o].deck()) if (S[o].seen.contains(id) || onBoard(seq, o, id)) seenDeck.add(id);
        DuelFx[] seenFx = null;
        if (P[o].fx() != null) {
            seenFx = new DuelFx[3];
            for (int st = 0; st < 3; st++) seenFx[st] = P[o].fx()[st] != null && S[o].fxSeen[st] ? P[o].fx()[st] : null;
        }
        Fighter foe = P[o].masked(seenDeck, seenFx);
        Fighter[] vp = i == 0 ? new Fighter[]{P[0], foe} : new Fighter[]{foe, P[1]};
        return new View(i, t, lastL, blind, vp, SideState.copy(S), P[o].deck().size() - seenDeck.size());
    }

    private static boolean onBoard(List<DuelCore.Arm> seq, int side, String id) {
        if (seq == null) return false;
        for (DuelCore.Arm a : seq) if (a.side() == side && id.equals(a.card())) return true;
        return false;
    }

    static List<String> sideSeq(List<DuelCore.Arm> seq, int i) {
        List<String> out = new ArrayList<>();
        for (DuelCore.Arm a : seq) if (a.side() == i) out.add(a.card());
        return out;
    }

    static List<String> optsNow(Fighter[] P, SideState[] S, int i, List<DuelCore.Arm> seq) {
        List<String> mine = sideSeq(seq, i);
        int left = S[i].mem;
        for (String id : mine) left -= DuelCore.costNow(P, S, i, id);
        List<String> out = new ArrayList<>();
        if (mine.size() >= DuelCore.armRoom(P, S, i)) return out;
        for (String id : DuelCore.choices(P, S, i)) if (!mine.contains(id) && DuelCore.costNow(P, S, i, id) <= left) out.add(id);
        return out;
    }

    static Eval evalSeq(View view, PlanWeights w, int burst, List<DuelCore.Arm> seq) {
        int i = view.me(), o = 1 - i;
        List<List<String>> arms = List.of(sideSeq(seq, 0), sideSeq(seq, 1));
        SideState[] sa = SideState.copy(view.S());
        TurnResult ra = DuelCore.resolveTurn(view.P(), sa, view.t(), 0, arms, new TurnOpt(false, true, i, seq));
        int p = ra.clash ? winProb(ra.pow[i], Math.round(ra.pow[o] * (100 + DuelRules.BRAIN_UNKNOWN * view.unknown()) / 100.0)) : (ra.w == i ? 1000 : 0);
        long v = p > 0 ? p * stateValue(view, w, burst, sa, ra) : 0;
        if (p < 1000) {
            SideState[] sb = SideState.copy(view.S());
            TurnResult rb = DuelCore.resolveTurn(view.P(), sb, view.t(), 0, arms, new TurnOpt(false, true, o, seq));
            v += (1000L - p) * stateValue(view, w, burst, sb, rb);
        }
        return new Eval(v, p, ra.spend[i]);
    }

    public record Board(List<DuelCore.Arm> seq, boolean passEnds) {}

    static final java.util.Set<String> LATE = java.util.Set.of("eraser", "ice", "stA", "stB", "stC", "mirror");

    static String brainStep(View view, Board board) {
        int i = view.me(), o = 1 - i;
        PlanWeights w = planOf(view.P()[i]);
        int burst = burstOf(view, w);
        List<DuelCore.Arm> seq = board.seq();
        List<String> opts = optsNow(view.P(), view.S(), i, seq), foeOpts = optsNow(view.P(), view.S(), o, seq);
        int n = opts.size();
        int left = view.S()[i].mem;
        for (String id : sideSeq(seq, i)) left -= DuelCore.costNow(view.P(), view.S(), i, id);
        List<String> bestU = null;
        long bestScore = 0, bestEdge = 0;
        boolean draft = view.S()[i].tune.maxArms() > 0;
        for (int mask = 0; mask < (1 << n); mask++) {
            List<String> u = new ArrayList<>();
            int cost = 0;
            for (int k = 0; k < n; k++) {
                if ((mask >> k & 1) != 0) {
                    u.add(opts.get(k));
                    cost += DuelCore.costNow(view.P(), view.S(), i, opts.get(k));
                }
            }
            if (cost > left || u.size() + sideSeq(seq, i).size() > DuelCore.armRoom(view.P(), view.S(), i)) continue;
            List<DuelCore.Arm> s1 = new ArrayList<>(seq);
            for (String id : u) s1.add(new DuelCore.Arm(i, id));
            long stay = evalSeq(view, w, burst, s1).score();
            long sc = 100 * stay;
            if (!(mask == 0 && board.passEnds()) && !foeOpts.isEmpty()) {
                long worst = stay;
                for (String r : foeOpts) {
                    List<DuelCore.Arm> s2 = new ArrayList<>(s1);
                    s2.add(new DuelCore.Arm(o, r));
                    long e = evalSeq(view, w, burst, s2).score();
                    if (e < worst) worst = e;
                }
                sc = DuelRules.BRAIN_FOE_ON * worst + (100 - DuelRules.BRAIN_FOE_ON) * stay;
            }
            long edge = draft ? powEdge(view, s1) : 0;
            if (bestU == null || sc > bestScore || (draft && sc == bestScore && edge > bestEdge)) {
                bestU = u;
                bestScore = sc;
                bestEdge = edge;
            }
        }
        if (bestU.isEmpty()) return null;
        for (String id : bestU) if (!LATE.contains(id)) return id;
        return bestU.get(0);
    }

    static long powEdge(View view, List<DuelCore.Arm> seq) {
        int i = view.me();
        TurnResult r = DuelCore.resolveTurn(view.P(), SideState.copy(view.S()), view.t(), 0, List.of(sideSeq(seq, 0), sideSeq(seq, 1)), new TurnOpt(false, true, i, seq));
        return r.clash && r.pow != null ? r.pow[i] - r.pow[1 - i] : 0;
    }

    static ArmPick brainWhy(View view, List<DuelCore.Arm> seq, int nOpts) {
        int i = view.me();
        PlanWeights w = planOf(view.P()[i]);
        int burst = burstOf(view, w);
        List<String> mine = sideSeq(seq, i);
        Eval b = evalSeq(view, w, burst, seq);
        long pwin = b.pwin() * 100;
        String why;
        if (nOpts == 0) why = "none";
        else if (mine.isEmpty()) why = pwin >= 50000 ? "saveWin" : "saveLose";
        else {
            List<DuelCore.Arm> without = new ArrayList<>();
            for (DuelCore.Arm a : seq) if (a.side() != i) without.add(a);
            long npw = evalSeq(view, w, burst, without).pwin() * 100;
            if (burst >= 50 && w.mem() > w.memLate() && mine.size() == nOpts && b.spend() >= 10) why = "allout";
            else if (mine.contains("skC") && pwin > npw) why = "guard";
            else if (npw < 50000 && pwin >= 50000) why = "flip";
            else if (pwin >= 50000) why = "press";
            else why = "hope";
        }
        return new ArmPick(mine, why, pwin, burst);
    }

    public static final Ctl BRAIN = new Ctl() {
        @Override
        public FormPick form(View view) {
            return brainForm(view);
        }

        @Override
        public String step(View view, Board board) {
            return brainStep(view, board);
        }

        @Override
        public ArmPick why(View view, List<DuelCore.Arm> seq, int nOpts) {
            return brainWhy(view, seq, nOpts);
        }
    };

    public static final Ctl AUTO = new Ctl() {
        @Override
        public FormPick form(View view) {
            return new FormPick(view.P()[view.me()].grown(), "auto");
        }

        @Override
        public String step(View view, Board board) {
            List<String> a = optsNow(view.P(), view.S(), view.me(), board.seq());
            return a.isEmpty() ? null : a.get(0);
        }
    };
}
