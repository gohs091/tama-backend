package com.tamagochi.tamagochi.domain.duel.engine;

import com.tamagochi.tamagochi.domain.duel.engine.DuelBrain.ArmPick;
import com.tamagochi.tamagochi.domain.duel.engine.DuelBrain.Ctl;
import com.tamagochi.tamagochi.domain.duel.engine.DuelBrain.FormPick;
import com.tamagochi.tamagochi.domain.duel.engine.DuelCore.FormPay;
import com.tamagochi.tamagochi.domain.duel.engine.DuelCore.TurnOpt;
import com.tamagochi.tamagochi.domain.duel.engine.DuelCore.TurnResult;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 카드 듀얼 한 판 (프론트 src/duel/dev/devJudge.ts 의 duel · judgeDuel). 스프링을 모르는 순수 자바이고 상태가 없다 (여러 스레드에서 같이 불러도 된다).
 * 입력(두 끄적이, 가방, 작전, 판 번호)이 같으면 결과도 같다. 기대값 파일(reference-duels-40.json)로 프론트와 같은지 본다.
 * 한 턴: ① 연필심이 찬다(1턴은 건너뜀) → ② 모습을 고른다(1턴과 아무도 잃지 않은 턴 뒤에는 둘 다 모른 채, 그 밖에는 지난 턴에 진 쪽만 상대 모습을 보고)
 * → ③ 독 → ③½ 턴 시작 효과(새순 · 비상 간식) → ④ 번갈아 켠다: 턴 플레이어(지난 턴에 이긴 쪽. 1턴은 운 · 아무도 잃지 않은 턴 뒤는 번갈아)부터 한 장 켜거나 넘기고, 두 쪽이 잇달아 넘기면 끝
 * → ⑤ 맞붙는다 (켠 순서가 지우개 · 얼음 · 포효 · 자세 · 거울 · 도구 쓰기의 뜻을 바꾼다) → ⑥ 켜진 스티커의 값을 낸다 → ⑦ 진 쪽은 낙서로
 */
public final class DuelJudge {

    private DuelJudge() {}

    /** 쪽마다 수를 두는 것: brain 두뇌 · auto 시험용(늘 가장 자란 모습, 켤 수 있는 것은 다 켬) */
    public static Ctl ctl(String name) {
        return "auto".equals(name) ? DuelBrain.AUTO : DuelBrain.BRAIN;
    }

    /** 두뇌 둘로 한 판 */
    public static DuelRaw.Duel duel(JudgePlayer a, JudgePlayer b, int seed) {
        return duel(a, b, seed, DuelBrain.BRAIN, DuelBrain.BRAIN);
    }

    public static DuelRaw.Duel duel(JudgePlayer a, JudgePlayer b, int seed, Ctl c0, Ctl c1) {
        return duel(a, b, seed, c0, c1, null, DuelTune.NONE, null);
    }

    /** 규칙 손잡이(드래프트)를 켠 한 판 */
    public static DuelRaw.Duel duel(JudgePlayer a, JudgePlayer b, int seed, Ctl c0, Ctl c1, DuelTune tune) {
        return duel(a, b, seed, c0, c1, null, tune, null);
    }

    /**
     * 수를 두는 쪽(Ctl)이 "여기서 멈춰"를 던지는 것 (직접 두기: 다음 수가 아직 없다). 두뇌 · 시험용은 던지지 않는다.
     * {@link #judgeUntilStop} 만 받아서 끝난 턴까지를 돌려준다 (그 밖에서 던지면 그대로 밖으로 나간다).
     */
    public static final class Stop extends RuntimeException {
        public Stop() {
            super(null, null, false, false);
        }
    }

    /** 멈출 수 있는 한 판: stopped 이면 match 에는 끝난 턴만 있고 result 는 뜻이 없다 */
    public record Stopped(DuelMatchView.Match match, boolean stopped) {}

    /**
     * {@link #judgeDuel} 과 같되, 수를 두는 쪽이 {@link Stop} 을 던지면 거기서 멈추고 그때까지 끝난 턴만 화면 모양으로 돌려준다 (viewer 0 기준).
     * 멈추지 않으면 judgeDuel 과 같은 값이다.
     */
    public static Stopped judgeUntilStop(String id, JudgePlayer a, JudgePlayer b, DuelMatchView.Face fa, DuelMatchView.Face fb, int seed, Ctl c0, Ctl c1) {
        return judgeUntilStop(id, a, b, fa, fb, seed, c0, c1, DuelTune.NONE);
    }

    /** 규칙 손잡이(드래프트)를 켠 멈출 수 있는 한 판 */
    public static Stopped judgeUntilStop(String id, JudgePlayer a, JudgePlayer b, DuelMatchView.Face fa, DuelMatchView.Face fb, int seed, Ctl c0, Ctl c1, DuelTune tune) {
        boolean[] stopped = {false};
        DuelRaw.Duel raw = duel(a, b, seed, c0, c1, stopped, tune, null);
        return new Stopped(view(id, raw, a, b, fa, fb, 0), stopped[0]);
    }

    /**
     * 한 판과, 턴마다의 까닭 (프론트 judgeDuel 의 { need: true }).
     * need[k]: k 번째 턴을 이긴 쪽의 계책 가운데 "그 한 장이 없었으면 그 턴을 못 이겼을 것" (맞붙지 않았거나 아무도 잃지 않은 턴은 빈 목록).
     * 하루 이야기(AwayStoryTeller)가 "그 계책으로 이겼다"고 말해도 되는지 여기에 묻는다.
     */
    public record Needed(DuelMatchView.Match match, List<List<String>> need) {}

    public static Needed judgeWithNeed(String id, JudgePlayer a, JudgePlayer b, DuelMatchView.Face fa, DuelMatchView.Face fb, int seed, Ctl c0, Ctl c1) {
        List<List<String>> need = new ArrayList<>();
        DuelRaw.Duel raw = duel(a, b, seed, c0, c1, null, DuelTune.NONE, need);
        return new Needed(view(id, raw, a, b, fa, fb, 0), need);
    }

    /** 가방에서 그 한 장을 뺀 끄적이 (까닭을 물을 때만 쓴다. 칸 번호도 프론트처럼 뺀 가방으로 센다) */
    private static Fighter without(Fighter f, String id) {
        List<String> deck = new ArrayList<>(f.deck());
        deck.remove(id);
        return new Fighter(f.types(), f.sv(), f.lp(), f.noZero(), f.inkMatch(), f.body(), f.faction(), f.fam(), List.copyOf(deck), f.grown(), f.plan(),
                f.evoCost(), f.fx(), f.inkFam(), f.inkRegion(), List.copyOf(deck));
    }

    private static DuelRaw.Duel duel(JudgePlayer a, JudgePlayer b, int seed, Ctl c0, Ctl c1, boolean[] stoppedOut, DuelTune tune, List<List<String>> needOut) {
        Fighter[] P = {check(a.fighter()), check(b.fighter())};
        Ctl[] ctl = {c0, c1};
        SideState[] S = DuelCore.newState();
        S[0].tune = tune;
        S[1].tune = tune;
        List<DuelRaw.Turn> log = new ArrayList<>();
        List<DuelRaw.Detail> detail = new ArrayList<>();
        List<Integer> wseq = new ArrayList<>();
        int[] paid = {0, 0}, evos = {0, 0}, spentAll = {0, 0};
        int lastL = -1, prevLead = -1, t = 0;
        int poisonP = (int) (double) DuelRules.card("poison").p();
        try {
        for (t = 0; t < DuelRules.MAX_TURNS; t++) {
            final int tt = t;
            List<String> note = new ArrayList<>();
            List<DuelEvent> events = new ArrayList<>();
            int mul = 1 + Math.floorDiv(t, DuelRules.LAP);
            int[] before = {S[0].mem, S[1].mem};
            DuelCore.income(S, t, lastL);
            int[] memIn = {S[0].mem - before[0], S[1].mem - before[1]};
            int[] who = t == 0 || lastL < 0 ? new int[]{0, 1} : new int[]{lastL};
            boolean blind = who.length == 2;
            String[] form = {null, null}, preFx = {null, null};
            int[] evoPaid = {0, 0}, startHeal = {0, 0};
            boolean[] evoShort = {false, false}, cut = {false, false};
            FormPick[] picks = new FormPick[who.length];
            for (int k = 0; k < who.length; k++) picks[k] = ctl[who[k]].form(DuelBrain.makeView(P, S, who[k], t, lastL, blind, null));
            for (int k = 0; k < who.length; k++) {
                int i = who[k];
                FormPay pl = DuelCore.applyForm(P, S, i, Math.max(0, Math.min(P[i].grown(), picks[k].stage())));
                paid[i] += pl.pay;
                evoPaid[i] = pl.pay + pl.sc;
                spentAll[i] += pl.pay + pl.sc;
                evos[i] += Math.max(0, pl.stage - pl.from);
                form[i] = picks[k].why();
                evoShort[i] = pl.isShort;
                cut[i] = pl.cut;
                if (pl.stage != pl.from || pl.isShort) {
                    DuelEvent e = new DuelEvent(i, "evolve").amount(pl.pay + pl.sc);
                    e.stage = pl.stage;
                    e.again = tt > 0;
                    e.isShort = pl.isShort;
                    if (pl.stage < pl.from) e.down = true;
                    if (pl.cut) e.card("shortcut");
                    events.add(e);
                }
                if (pl.cut) note.add(i == 0 ? "지름길" : "상대의 지름길");
                if (pl.bounce != 0) {
                    note.add((i == 0 ? "효과 " : "상대 효과 ") + DuelEffects.fxName("bounce-back"));
                    events.add(new DuelEvent(i, "fx").fx("bounce-back").amount(pl.bounceOff));
                    preFx[i] = "bounce-back";
                }
                if (pl.heal != 0) {
                    note.add((i == 0 ? "효과 " : "상대 효과 ") + DuelEffects.fxName("evo-heal") + ": +" + pl.heal);
                    events.add(new DuelEvent(i, "fx").fx("evo-heal").amount(pl.heal));
                    preFx[i] = "evo-heal";
                    startHeal[i] += pl.heal;
                }
            }
            boolean[] hit = DuelCore.poisonTick(S);
            int[] startLoss = {0, 0};
            for (int i = 0; i < 2; i++) {
                if (hit[i]) {
                    startLoss[i] = poisonP;
                    events.add(new DuelEvent(i, "poisonTick").card("poison").amount(poisonP));
                    note.add((i == 0 ? "내가" : "상대가") + " 독으로 -" + poisonP);
                }
            }
            if (S[0].life <= 0 || S[1].life <= 0) {
                log.add(new DuelRaw.Turn(t, mul, note, new int[]{S[0].life, S[1].life}, new int[]{S[0].mem, S[1].mem}, null, null,
                        new int[]{S[0].stage, S[1].stage}, null, -1, 0, form, evoPaid, null, null, null, null, null, null, null, null, null, null, null));
                List<List<DuelSlot>> now = List.of(DuelCore.slotsOf(P, S, 0), DuelCore.slotsOf(P, S, 1));
                detail.add(new DuelRaw.Detail(startLoss, startHeal, preFx, seenNow(S), events, now, now, false, new int[]{S[0].stage, S[1].stage},
                        memIn, evoPaid, evoShort, new boolean[]{false, false}, new boolean[]{false, false}, null, null, null, null, null, null, null));
                if (needOut != null) needOut.add(List.of());
                break;
            }
            // 새순 · 비상 간식: 독 다음, 켤 스티커를 고르기 전
            int[] grew = DuelCore.fxTick(P, S, t, -1);
            for (int i = 0; i < 2; i++) {
                if (grew[i] != 0) {
                    String ft = DuelCore.fxNow(P, S, i).t();
                    note.add((i == 0 ? "효과 " : "상대 효과 ") + DuelEffects.fxName(ft) + ": +" + grew[i]);
                    events.add(new DuelEvent(i, "fx").fx(ft).amount(grew[i]));
                    preFx[i] = ft;
                    startHeal[i] += grew[i];
                }
            }
            // 번갈아 켜기: 턴 플레이어부터 한 장 켜거나 넘긴다. 켠 딱지는 이번 턴 판 위에서 두 쪽 모두 안다 (makeView 의 seq).
            //   끝나는 법(DuelRules.END): BOTH 두 쪽이 잇달아 넘기면 · LEAD 턴 플레이어가 넘기면 (상대가 한 번이라도 고른 뒤)
            int lead = DuelCore.leadOf(t, seed, lastL, prevLead);
            prevLead = lead;
            List<DuelEvent> startEvents = List.copyOf(events);
            ctl[0].armStart(t, lead, startEvents);
            ctl[1].armStart(t, lead, startEvents);
            List<DuelCore.Arm> seq = new ArrayList<>(), steps = new ArrayList<>();
            int[] n0 = {DuelCore.choices(P, S, 0).size(), DuelCore.choices(P, S, 1).size()}, next = {0, 0};
            int passes = 0, actor = lead;
            while (true) {
                boolean ends = passes == 1 || (DuelRules.END == DuelRules.ArmEnd.LEAD && actor == lead && !steps.isEmpty());
                String pk = ctl[actor].step(DuelBrain.makeView(P, S, actor, t, lastL, false, seq), new DuelBrain.Board(List.copyOf(seq), ends));
                if (pk != null && DuelBrain.optsNow(P, S, actor, seq).contains(pk)) {
                    DuelCore.Arm last = steps.isEmpty() ? null : steps.get(steps.size() - 1);
                    if (last != null && last.side() == 1 - actor && last.card() != null) next[actor]++; // 상대가 켠 바로 뒤에 켰다
                    seq.add(new DuelCore.Arm(actor, pk));
                    steps.add(new DuelCore.Arm(actor, pk));
                    passes = 0;
                } else {
                    steps.add(new DuelCore.Arm(actor, null));
                    passes++;
                    if (ends) break;
                }
                actor = 1 - actor;
            }
            List<List<String>> arms = List.of(DuelBrain.sideSeq(seq, 0), DuelBrain.sideSeq(seq, 1));
            ArmPick[] arm = new ArmPick[2];
            for (int i = 0; i < 2; i++) {
                ArmPick w = ctl[i].why(DuelBrain.makeView(P, S, i, t, lastL, false, seq), seq, n0[i]);
                arm[i] = w != null ? w : new ArmPick(arms.get(i), "auto", 0, 0);
            }
            SideState[] S0 = needOut == null ? null : SideState.copy(S);
            TurnResult r = DuelCore.resolveTurn(P, S, t, seed, arms, new TurnOpt(true, false, -1, seq));
            if (needOut != null) {
                // 까닭: 이긴 쪽에서 켜진 계책을 한 장씩 가방에서 빼고 같은 턴을 다시 풀어, 이긴 쪽이 바뀌면 그 계책이 이 턴의 까닭이다
                List<String> need = new ArrayList<>();
                if (r.clash && r.lost > 0) {
                    LinkedHashSet<String> mine = new LinkedHashSet<>(r.fired.get(r.w));
                    mine.addAll(r.lit.get(r.w));
                    for (String id : mine) {
                        Fighter[] Q = {P[0], P[1]};
                        Q[r.w] = without(P[r.w], id);
                        List<DuelCore.Arm> sq = new ArrayList<>();
                        for (DuelCore.Arm x : seq) if (!(x.side() == r.w && id.equals(x.card()))) sq.add(x);
                        TurnResult rr = DuelCore.resolveTurn(Q, SideState.copy(S0), t, seed, List.of(DuelBrain.sideSeq(sq, 0), DuelBrain.sideSeq(sq, 1)), new TurnOpt(false, false, -1, sq));
                        if (!rr.clash || rr.w != r.w || rr.lost <= 0) need.add(id);
                    }
                }
                needOut.add(need);
            }
            spentAll[0] += r.spend[0];
            spentAll[1] += r.spend[1];
            wseq.add(r.w);
            lastL = r.lost > 0 ? r.l : -1;
            List<String> notes = new ArrayList<>(note);
            notes.addAll(r.note);
            List<String> rest = new ArrayList<>();
            for (String id : P[0].deck()) {
                if (DuelRules.card(id).passive()) rest.add("");
                else if (S[0].burned.contains(id)) rest.add("버림");
                else if (DuelCore.spent(P, S, 0, id)) rest.add("다 씀");
                else rest.add(S[0].cdOf(id) > 0 ? S[0].cdOf(id) + "턴 쉼" : "");
            }
            log.add(new DuelRaw.Turn(t, r.mul, notes, new int[]{S[0].life, S[1].life}, new int[]{S[0].mem, S[1].mem}, r.ty.clone(), r.sk.clone(),
                    r.st, r.fus, r.w, r.lost, form, evoPaid, r.fx, lead, steps, arms, new String[]{arm[0].why(), arm[1].why()},
                    new int[]{arm[0].burst(), arm[1].burst()}, r.spend, memIn, r.reply, next, rest));
            DuelCore.TurnRecordRaw rec = r.rec;
            // 지름길로 다시 진화한 턴은 지름길 칸도 켜진 것으로 보인다
            for (int i = 0; i < 2; i++) {
                if (!cut[i]) continue;
                List<String> deck = P[i].deck();
                for (int k = 0; k < deck.size(); k++) {
                    DuelSlot s = rec.slots.get(i).get(k);
                    if (deck.get(k).equals("shortcut") && (s.state().equals("always") || s.state().equals("on"))) rec.slots.get(i).set(k, s.lit());
                }
            }
            List<DuelEvent> allEvents = new ArrayList<>(events);
            allEvents.addAll(rec.events);
            String[] fxLit = {r.fx[0] != null ? r.fx[0] : preFx[0], r.fx[1] != null ? r.fx[1] : preFx[1]};
            boolean[] lit = new boolean[2];
            for (int i = 0; i < 2; i++) lit[i] = r.fired.get(i).size() + r.lit.get(i).size() > 0 || cut[i];
            boolean clash = r.clash;
            detail.add(new DuelRaw.Detail(startLoss, startHeal, fxLit, seenNow(S), allEvents, rec.slots,
                    List.of(DuelCore.slotsOf(P, S, 0), DuelCore.slotsOf(P, S, 1)), true, r.st, memIn, evoPaid, evoShort,
                    new boolean[]{r.reverted && r.l == 0, r.reverted && r.l == 1}, lit,
                    clash ? rec.skill : null, clash ? rec.skillFrom : null, clash ? r.pow : null,
                    clash ? rec.zeroed : null, clash ? rec.halved : null, clash ? rec.unblocked : null, r.answered));
            if (S[0].life <= 0 || S[1].life <= 0) {
                t++;
                break;
            }
        }
        } catch (Stop stop) {
            if (stoppedOut == null) throw stop;
            stoppedOut[0] = true;
        }
        int win = S[0].life == S[1].life ? (seed % 2) : (S[0].life > S[1].life ? 0 : 1);
        List<List<Integer>> fxSeen = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            List<Integer> st = new ArrayList<>();
            for (int k = 0; k < 3; k++) if (S[i].fxSeen[k]) st.add(k);
            fxSeen.add(st);
        }
        return new DuelRaw.Duel(win, t, new int[]{S[0].life, S[1].life}, new int[]{S[0].mem, S[1].mem}, log, wseq, paid, evos, spentAll, fxSeen, detail);
    }

    private static boolean[][] seenNow(SideState[] S) {
        return new boolean[][]{S[0].fxSeen.clone(), S[1].fxSeen.clone()};
    }

    /** 판정에 들어갈 수 있는 값인가 (가방은 판정이 아는 스티커, 타입 셋 · 기술 숫자 셋) */
    private static Fighter check(Fighter f) {
        if (f.types() == null || f.types().length != 3 || f.sv().length != 3 || f.lp().length != 3 || f.evoCost().length != 2) {
            throw new IllegalArgumentException("판정 값의 모양이 다르다");
        }
        if (f.grown() < 0 || f.grown() > 2) throw new IllegalArgumentException("키운 단계: " + f.grown());
        for (String id : f.deck()) DuelRules.card(id);
        return f;
    }

    /**
     * 판정 결과를 화면이 받는 모양으로 (프론트 judgeDuel). 상대 쪽 스티커 까닭(armWhy)은 그 턴에 상대 스티커가 하나라도 켜졌을 때만 싣는다.
     */
    public static DuelMatchView.Match judgeDuel(String id, JudgePlayer a, JudgePlayer b, DuelMatchView.Face fa, DuelMatchView.Face fb, int seed, Ctl c0, Ctl c1) {
        return view(id, duel(a, b, seed, c0, c1, null, DuelTune.NONE, null), a, b, fa, fb, 0);
    }

    /**
     * 한 판을 한 번만 판정하고 두 사람 각자가 받는 모양을 둘 다 만든다 ([0] a 가 받는 것 = {@link #judgeDuel} 과 같은 값 · [1] b 가 받는 것).
     * 다른 것은 armWhy 하나다: 받는 사람 쪽 까닭은 늘 싣고, 상대 쪽 까닭은 그 턴에 상대 스티커가 하나라도 켜졌을 때만. 가방을 가리는 일은 부르는 쪽이 한다.
     */
    public static DuelMatchView.Match[] judgeDuelBoth(String id, JudgePlayer a, JudgePlayer b, DuelMatchView.Face fa, DuelMatchView.Face fb, int seed, Ctl c0, Ctl c1) {
        DuelRaw.Duel raw = duel(a, b, seed, c0, c1, null, DuelTune.NONE, null);
        return new DuelMatchView.Match[]{view(id, raw, a, b, fa, fb, 0), view(id, raw, a, b, fa, fb, 1)};
    }

    /** 판정 결과 → viewer(0 · 1) 가 받는 모양 */
    private static DuelMatchView.Match view(String id, DuelRaw.Duel raw, JudgePlayer a, JudgePlayer b, DuelMatchView.Face fa, DuelMatchView.Face fb, int viewer) {
        JudgePlayer[] players = {a, b};
        DuelMatchView.Face[] faces = {fa, fb};
        Fighter[] F = {a.fighter(), b.fighter()};
        List<DuelMatchView.Side> sides = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            Fighter p = F[i];
            List<DuelMatchView.DeckCard> deck = new ArrayList<>();
            for (String c : p.deck()) {
                deck.add(new DuelMatchView.DeckCard(c, DuelRules.cardName(c), DuelRules.CARD_ICONS.getOrDefault(c, "⭐"), DuelCore.alwaysOn(c), 1));
            }
            List<DuelMatchView.SideEffect> effects = Arrays.asList(null, sideEffect(p.fxAt(1)), sideEffect(p.fxAt(2)));
            sides.add(new DuelMatchView.Side(faces[i].name(), faces[i].looks(), DuelRules.START_LIFE, DuelRules.MEM_START, DuelRules.MEM_CAP, p.types()[0], deck,
                    p.plan() != null ? p.plan() : "allin", p.grown(), p.evoCost(), p.sv(), p.types().clone(), p.lp(), p.noZero(), effects));
        }
        List<DuelMatchView.Turn> turns = new ArrayList<>();
        DuelMatchView.TurnSide[] prev = null;
        for (int k = 0; k < raw.log().size(); k++) {
            DuelRaw.Turn r = raw.log().get(k);
            DuelRaw.Detail d = raw.detail().get(k);
            DuelMatchView.TurnSide[] both = new DuelMatchView.TurnSide[2];
            for (int i = 0; i < 2; i++) {
                int stage = d.clash() ? r.st()[i] : d.stage()[i];
                boolean showWhy = i == viewer || d.lit()[i];
                int memoryFx = 0;
                for (DuelEvent e : d.events()) if (e.side == i && "fx".equals(e.effect) && "doodle-dodge".equals(e.fx)) memoryFx += e.amount == null ? 0 : e.amount.intValue();
                boolean fused = d.clash() ? r.fus() != null && r.fus()[i] : prev != null && prev[i].fused();
                String type = d.clash() && r.ty() != null ? r.ty()[i] : (prev != null ? prev[i].type() : players[i].types().get(0));
                boolean hasSkill = d.skill() != null && d.power() != null;
                both[i] = new DuelMatchView.TurnSide(stage, fused, type, d.startLoss()[i], r.life()[i], r.mem()[i], d.memIn()[i],
                        r.spend() != null ? r.spend()[i] : 0, r.form()[i] != null, r.form()[i], showWhy && r.why() != null ? r.why()[i] : null,
                        d.slots().get(i), d.slotsAfter().get(i), d.evoPaid()[i], d.evoShort()[i], d.reverted()[i], d.startHeal()[i], memoryFx,
                        d.fxLit()[i], d.fxSeen()[i].clone(),
                        hasSkill ? d.skill()[i] : null, hasSkill ? (d.skillFrom() != null ? d.skillFrom()[i] : d.skill()[i]) : null,
                        hasSkill ? Math.round(d.power()[i] / 1000.0) : null, hasSkill ? d.zeroed()[i] : null,
                        hasSkill ? d.halved()[i] : null, hasSkill ? d.unblocked()[i] : null);
            }
            prev = both;
            List<DuelMatchView.Step> steps = null;
            if (r.seq() != null) {
                steps = new ArrayList<>();
                for (DuelCore.Arm st : r.seq()) {
                    boolean reply = st.card() != null && d.answered() != null && d.answered().get(st.side()).contains(st.card());
                    steps.add(new DuelMatchView.Step(st.side() == 0 ? 0 : 1, st.card(), reply ? Boolean.TRUE : null));
                }
            }
            Integer lead = r.lead() != null && (r.lead() == 0 || r.lead() == 1) ? r.lead() : null;
            turns.add(new DuelMatchView.Turn(r.t() + 1, r.mul(), r.w() == 0 || r.w() == 1 ? r.w() : null, r.lost(), List.of(both), d.events(), lead, steps));
        }
        int[] life = raw.life();
        DuelMatchView.Result result = new DuelMatchView.Result(raw.win() == 0 ? 0 : 1, raw.turns(), life.clone(), life[0] == life[1], raw.paid(), raw.spent());
        return new DuelMatchView.Match(id, sides, turns, result);
    }

    static DuelMatchView.SideEffect sideEffect(DuelFx f) {
        if (f == null) return null;
        return new DuelMatchView.SideEffect(f.t(), DuelEffects.fxName(f.t()), DuelEffectText.text(f), DuelEffectText.more(f), DuelEffects.cutOf(f), DuelEffectText.needs(f));
    }
}
