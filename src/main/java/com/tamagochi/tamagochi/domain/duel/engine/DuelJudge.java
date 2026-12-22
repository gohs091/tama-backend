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

public final class DuelJudge {

    private DuelJudge() {}

    public static Ctl ctl(String name) {
        return "auto".equals(name) ? DuelBrain.AUTO : DuelBrain.BRAIN;
    }

    public static DuelRaw.Duel duel(JudgePlayer a, JudgePlayer b, int seed) {
        return duel(a, b, seed, DuelBrain.BRAIN, DuelBrain.BRAIN);
    }

    public static DuelRaw.Duel duel(JudgePlayer a, JudgePlayer b, int seed, Ctl c0, Ctl c1) {
        return duel(a, b, seed, c0, c1, null, DuelTune.NONE, null);
    }

    public static DuelRaw.Duel duel(JudgePlayer a, JudgePlayer b, int seed, Ctl c0, Ctl c1, DuelTune tune) {
        return duel(a, b, seed, c0, c1, null, tune, null);
    }

    public static final class Stop extends RuntimeException {
        public Stop() {
            super(null, null, false, false);
        }
    }

    public record Stopped(DuelMatchView.Match match, boolean stopped) {}

    public static Stopped judgeUntilStop(String id, JudgePlayer a, JudgePlayer b, DuelMatchView.Face fa, DuelMatchView.Face fb, int seed, Ctl c0, Ctl c1) {
        return judgeUntilStop(id, a, b, fa, fb, seed, c0, c1, DuelTune.NONE);
    }

    public static Stopped judgeUntilStop(String id, JudgePlayer a, JudgePlayer b, DuelMatchView.Face fa, DuelMatchView.Face fb, int seed, Ctl c0, Ctl c1, DuelTune tune) {
        boolean[] stopped = {false};
        DuelRaw.Duel raw = duel(a, b, seed, c0, c1, stopped, tune, null);
        return new Stopped(view(id, raw, a, b, fa, fb, 0), stopped[0]);
    }

    public record Needed(DuelMatchView.Match match, List<List<String>> need) {}

    public static Needed judgeWithNeed(String id, JudgePlayer a, JudgePlayer b, DuelMatchView.Face fa, DuelMatchView.Face fb, int seed, Ctl c0, Ctl c1) {
        List<List<String>> need = new ArrayList<>();
        DuelRaw.Duel raw = duel(a, b, seed, c0, c1, null, DuelTune.NONE, need);
        return new Needed(view(id, raw, a, b, fa, fb, 0), need);
    }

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
                    if (last != null && last.side() == 1 - actor && last.card() != null) next[actor]++;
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

    private static Fighter check(Fighter f) {
        if (f.types() == null || f.types().length != 3 || f.sv().length != 3 || f.lp().length != 3 || f.evoCost().length != 2) {
            throw new IllegalArgumentException("판정 값의 모양이 다르다");
        }
        if (f.grown() < 0 || f.grown() > 2) throw new IllegalArgumentException("키운 단계: " + f.grown());
        for (String id : f.deck()) DuelRules.card(id);
        return f;
    }

    public static DuelMatchView.Match judgeDuel(String id, JudgePlayer a, JudgePlayer b, DuelMatchView.Face fa, DuelMatchView.Face fb, int seed, Ctl c0, Ctl c1) {
        return view(id, duel(a, b, seed, c0, c1, null, DuelTune.NONE, null), a, b, fa, fb, 0);
    }

    public static DuelMatchView.Match[] judgeDuelBoth(String id, JudgePlayer a, JudgePlayer b, DuelMatchView.Face fa, DuelMatchView.Face fb, int seed, Ctl c0, Ctl c1) {
        DuelRaw.Duel raw = duel(a, b, seed, c0, c1, null, DuelTune.NONE, null);
        return new DuelMatchView.Match[]{view(id, raw, a, b, fa, fb, 0), view(id, raw, a, b, fa, fb, 1)};
    }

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
