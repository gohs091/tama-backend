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

    /** 쪽마다 수를 두는 것: 모습 · 한 걸음(켤 딱지 하나, 넘기면 null) · (있으면) 켜기가 끝난 뒤의 까닭. why 가 null 이면 까닭은 auto */
    public interface Ctl {
        FormPick form(View view);

        String step(View view, Board board);

        default ArmPick why(View view, List<DuelCore.Arm> seq, int nOpts) {
            return null;
        }

        /** 번갈아 켜기를 막 시작할 때 (턴 t · 턴 플레이어 lead · 이번 턴 시작에 일어난 일, 바꾸지 말 것). 판에는 아무 영향이 없다 (직접 두기가 기록에 쓴다) */
        default void armStart(int t, int lead, List<DuelEvent> startEvents) {
        }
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
        if (!me.tune.freeEvo()) v += roundDiv100(memW * DuelRules.BRAIN_KEEP * evoHeartsTo(me.stage, p.evoCost()));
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
        int room = DuelCore.armRoom(view.P(), view.S(), o);
        if (known.size() > room) known = known.subList(0, room);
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
            // 드래프트(칸 닫힘)는 "자랄수록 좋다" 덤을 빼고 계책까지 센 점수로만 고른다: 자라면 4 · 5번 칸이 닫혀 그 칸의 계책(예: 거인 사냥)을 못 쓴다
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

    /**
     * 두뇌에게 보여 주는 것: 상대의 가방은 이 듀얼에서 드러난 스티커와 이번 턴에 판 위에 켠 것(seq)만, 상대의 효과는 드러난 모습의 것만, 상대의 작전은 모른다.
     * 판 위에 켠 것은 그 턴에만 보인다. 다음 턴까지 기억하는 것(S.seen)은 효과를 냈거나 이름이 불린 딱지
     */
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

    // ── 번갈아 켜기 (계산판 40번의 sideSeq · optsNow · evalSeq · brainStep · brainWhy) ──

    /** 한쪽이 이번 턴에 켠 것 (켠 순서) */
    static List<String> sideSeq(List<DuelCore.Arm> seq, int i) {
        List<String> out = new ArrayList<>();
        for (DuelCore.Arm a : seq) if (a.side() == i) out.add(a.card());
        return out;
    }

    /** 지금 한 장 더 켤 수 있는 것 (칸 순서): 고를 수 있고, 이번 턴에 아직 안 켰고, 먼저 켠 것의 값을 뺀 연필심이 그 값만큼 있다 */
    static List<String> optsNow(Fighter[] P, SideState[] S, int i, List<DuelCore.Arm> seq) {
        List<String> mine = sideSeq(seq, i);
        int left = S[i].mem;
        for (String id : mine) left -= DuelCore.costNow(P, S, i, id);
        List<String> out = new ArrayList<>();
        if (mine.size() >= DuelCore.armRoom(P, S, i)) return out; // 드래프트: 한 턴 상한
        for (String id : DuelCore.choices(P, S, i)) if (!mine.contains(id) && DuelCore.costNow(P, S, i, id) <= left) out.add(id);
        return out;
    }

    /** 켠 순서(seq)대로 맞붙었을 때의 점수(정수) · 이길 확률(천분율) · 낼 값 */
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

    /** 번갈아 켜기에서 지금 판 위의 모습: seq 이번 턴에 켠 순서 (넘김 빼고) · passEnds 내가 넘기면 켜기가 끝난다 */
    public record Board(List<DuelCore.Arm> seq, boolean passEnds) {}

    /** 순서를 타는 딱지: 상대가 먼저 켠 것을 보고 켜야 뜻이 있어 묶음 안에서 뒤로 미룬다 */
    static final java.util.Set<String> LATE = java.util.Set.of("eraser", "ice", "stA", "stB", "stC", "mirror");

    /**
     * 한 걸음: 지금 켤 수 있는 것(opts)의 모든 묶음 U(값의 합이 남은 연필심 안)를 판 위에 얹어 본다. 묶음마다 점수 = 받아치지 않을 때와
     * 상대가 아는 딱지 하나로 받아칠 때(내게 가장 나쁜 것)를 BRAIN_FOE_ON 무게로 섞은 것. 빈 묶음(넘김)은 내가 넘기는 순간 끝난다면 받아치기를 보지 않는다.
     * 가장 좋은 묶음이 비면 넘기고(null), 아니면 그 묶음에서 한 장을 켠다 (순서를 타는 딱지는 뒤로, 그 밖에는 칸 순서). 같은 점수면 묶음 번호가 작은 쪽
     */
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
            // 드래프트 두뇌: 점수가 같으면(이길 확률이 0 이거나 1 이라 묶음이 다 같아 보일 때) 위력 차를 더 벌리는 쪽.
            // 예전에는 빈 묶음(넘김)이 먼저라 지는 턴에 연필심이 상한에 차도록 넘기기만 했다 (로컬 판: 10턴 내내 계책 0장)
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

    /** 내 위력 - 상대 위력 (운 뺌, 보이는 것만). 맞붙지 않으면 0 */
    static long powEdge(View view, List<DuelCore.Arm> seq) {
        int i = view.me();
        TurnResult r = DuelCore.resolveTurn(view.P(), SideState.copy(view.S()), view.t(), 0, List.of(sideSeq(seq, 0), sideSeq(seq, 1)), new TurnOpt(false, true, i, seq));
        return r.clash && r.pow != null ? r.pow[i] - r.pow[1 - i] : 0;
    }


    /** 켜기가 끝난 뒤 한쪽의 까닭 (brainArm 과 같은 갈래. nOpts 켜기를 시작할 때 고를 수 있던 수. pwin 십만분율) */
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

    /** 두뇌 */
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

    /** 시험용: 늘 가장 자란 모습으로, 켤 수 있는 것은 칸 순서대로 한 장씩 다 켠다 (까닭은 auto) */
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
