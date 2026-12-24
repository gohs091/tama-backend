package com.tamagochi.tamagochi.domain.duel.engine;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.tamagochi.tamagochi.domain.duel.engine.DuelBrain.ArmPick;
import com.tamagochi.tamagochi.domain.duel.engine.DuelBrain.Board;
import com.tamagochi.tamagochi.domain.duel.engine.DuelBrain.Ctl;
import com.tamagochi.tamagochi.domain.duel.engine.DuelBrain.FormPick;
import com.tamagochi.tamagochi.domain.duel.engine.DuelBrain.View;
import com.tamagochi.tamagochi.domain.duel.engine.DuelCore.FormPay;
import com.tamagochi.tamagochi.domain.duel.engine.DuelCore.TurnOpt;
import com.tamagochi.tamagochi.domain.duel.engine.DuelCore.TurnResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class DuelManual {

    private DuelManual() {}

    public enum Kind { ARM, PASS, EVOLVE, STAY }

    public record Move(int t, Kind kind, String card) {
        public String code() {
            return t + ":" + kind + (kind == Kind.ARM ? ":" + card : "");
        }

        public static Move parse(String code) {
            String[] p = code.split(":", 3);
            Kind k = Kind.valueOf(p[1]);
            return new Move(Integer.parseInt(p[0]), k, k == Kind.ARM ? p[2] : null);
        }

        public boolean sameAs(String asked) {
            if (asked == null) return false;
            String a = asked.trim();
            return switch (kind) {
                case ARM -> a.equals(card);
                case PASS -> a.equalsIgnoreCase("PASS");
                case EVOLVE -> a.equalsIgnoreCase("EVOLVE");
                case STAY -> a.equalsIgnoreCase("STAY") || a.equalsIgnoreCase("PASS");
            };
        }
    }

    public record Status(int poison, int rust, int curse, int ice) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Hint(int[] win, int[] lose, Integer poison, Integer curse, Integer rust, Integer ice, Boolean keep) {}

    public record Hand(String card, boolean can, String why, Integer rest, int cost, int[] pow, Hint hint) {}

    public record Evo(Integer to, int cost, boolean can, String why, int[] pow) {}

    public record Now(int t, int lead, boolean form, boolean canArm, List<Object[]> seq, List<Object[]> steps, List<int[]> pows,
                      boolean passEnds, int[] life, int[] mem, int[] stage, String[] type, List<Status> status, int memLeft,
                      List<DuelEvent> startEvents, List<Hand> hand, Evo evo, Integer armsLeft) {
        public boolean canArmCard(String card) {
            if (!canArm) return false;
            for (Hand h : hand) if (h.card().equals(card)) return h.can();
            return false;
        }

        public boolean anyCard() {
            for (Hand h : hand) if (h.can()) return true;
            return false;
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Event(String kind, Integer t, Integer side, String card, Integer lead, List<DuelEvent> events, Integer winner) {
        static Event step(int t, int side, String card) {
            return new Event("STEP", t, side, card, null, null, null);
        }
    }

    public record State(boolean done, DuelMatchView.Match match, Now now, List<Event> events, int[] eventAt, int used) {
        public List<Event> eventsFrom(int k) {
            int from = k < 0 || eventAt.length == 0 ? 0 : eventAt[Math.min(k, eventAt.length - 1)];
            return List.copyOf(events.subList(Math.min(from, events.size()), events.size()));
        }

        public Integer winner() {
            return done ? match.result().winner() : null;
        }
    }

    private static final class Mine implements Ctl {
        final List<Move> moves;
        final int seed;
        final List<Event> events = new ArrayList<>();
        final int[] eventAt;
        int k = 0, used = 0, prevLead = -1;
        final java.util.Map<Integer, boolean[]> formNote = new java.util.HashMap<>();
        final java.util.Map<Integer, List<DuelEvent>> startOf = new java.util.HashMap<>();
        final java.util.Map<Integer, Integer> leadOf = new java.util.HashMap<>();
        Pause pause;

        Mine(List<Move> moves, int seed) {
            this.moves = moves;
            this.seed = seed;
            this.eventAt = new int[moves.size()];
            java.util.Arrays.fill(eventAt, -1);
        }

        Move peek(int t) {
            while (k < moves.size() && moves.get(k).t() < t) k++;
            return k < moves.size() && moves.get(k).t() == t ? moves.get(k) : null;
        }

        void take() {
            eventAt[k] = events.size();
            used++;
            k++;
        }

        @Override
        public FormPick form(View view) {
            int t = view.t(), target = view.S()[0].stage;
            boolean[] note = {true, false};
            formNote.put(t, note);
            while (evoBlock(view.P(), view.S(), target) == null) {
                Move m = peek(t);
                if (m == null) {
                    pause = new Pause(view, List.of(), false, true, target, DuelCore.leadOf(t, seed, view.lastL(), prevLead));
                    throw new DuelJudge.Stop();
                }
                if (m.kind() == Kind.EVOLVE) {
                    take();
                    target++;
                    note[1] = true;
                    continue;
                }
                if (m.kind() == Kind.STAY) take();
                break;
            }
            return new FormPick(target, "auto");
        }

        @Override
        public String step(View view, Board board) {
            int t = view.t();
            if (DuelBrain.optsNow(view.P(), view.S(), 0, board.seq()).isEmpty()) {
                events.add(Event.step(t, 0, null));
                return null;
            }
            Move m = peek(t);
            while (m != null && (m.kind() == Kind.EVOLVE || m.kind() == Kind.STAY)) {
                k++;
                m = peek(t);
            }
            if (m == null) {
                pause = new Pause(view, List.copyOf(board.seq()), board.passEnds(), false, view.S()[0].stage, leadOf.getOrDefault(t, 0));
                throw new DuelJudge.Stop();
            }
            take();
            String card = m.kind() == Kind.ARM && DuelBrain.optsNow(view.P(), view.S(), 0, board.seq()).contains(m.card()) ? m.card() : null;
            events.add(Event.step(t, 0, card));
            return card;
        }

        @Override
        public ArmPick why(View view, List<DuelCore.Arm> seq, int nOpts) {
            events.add(new Event("CLASH", view.t(), null, null, null, null, null));
            return null;
        }

        @Override
        public void armStart(int t, int lead, List<DuelEvent> startEvents) {
            prevLead = lead;
            leadOf.put(t, lead);
            startOf.put(t, startEvents);
            events.add(new Event("TURN_START", t, null, null, lead, startEvents, null));
        }
    }

    private static final class Foe implements Ctl {
        final List<Event> events;

        Foe(List<Event> events) {
            this.events = events;
        }

        @Override
        public FormPick form(View view) {
            return DuelBrain.BRAIN.form(view);
        }

        @Override
        public String step(View view, Board board) {
            String pk = DuelBrain.BRAIN.step(view, board);
            boolean ok = pk != null && DuelBrain.optsNow(view.P(), view.S(), 1, board.seq()).contains(pk);
            events.add(Event.step(view.t(), 1, ok ? pk : null));
            return pk;
        }

        @Override
        public ArmPick why(View view, List<DuelCore.Arm> seq, int nOpts) {
            return DuelBrain.BRAIN.why(view, seq, nOpts);
        }
    }

    private record Pause(View view, List<DuelCore.Arm> seq, boolean passEnds, boolean form, int target, int lead) {}

    public static State play(String id, JudgePlayer me, JudgePlayer foe, DuelMatchView.Face fMe, DuelMatchView.Face fFoe, int seed, List<Move> moves) {
        return play(id, me, foe, fMe, fFoe, seed, moves, DuelTune.NONE);
    }

    public static State draft(String id, JudgePlayer me, JudgePlayer foe, DuelMatchView.Face fMe, DuelMatchView.Face fFoe, int seed, List<Move> moves) {
        return play(id, me, foe, fMe, fFoe, seed, moves, DuelTune.DRAFT);
    }

    public static State play(String id, JudgePlayer me, JudgePlayer foe, DuelMatchView.Face fMe, DuelMatchView.Face fFoe, int seed, List<Move> moves, DuelTune tune) {
        Mine mine = new Mine(moves, seed);
        Foe brain = new Foe(mine.events);
        DuelJudge.Stopped run = DuelJudge.judgeUntilStop(id, me, foe, fMe, fFoe, seed, mine, brain, tune);
        List<Event> events = mine.events;
        if (!run.stopped()) {
            events.add(new Event("END", null, null, null, null, null, run.match().result().winner()));
            return new State(true, run.match(), null, events, fill(mine.eventAt, events.size()), mine.used);
        }
        DuelMatchView.Match done = new DuelMatchView.Match(run.match().id(), run.match().sides(), run.match().turns(), null);
        Now now = now(mine, mine.pause, seed);
        return new State(false, done, now, events, fill(mine.eventAt, events.size()), mine.used);
    }

    private static int[] fill(int[] at, int end) {
        int[] out = at.clone();
        for (int i = 0; i < out.length; i++) if (out[i] < 0) out[i] = end;
        return out;
    }

    private static String evoBlock(Fighter[] P, SideState[] S, int target) {
        if (target >= P[0].grown() || target >= 2) return "MAXED";
        return evoTo(P, S, target + 1).stage == target + 1 ? null : "MEMORY";
    }

    private static FormPay evoTo(Fighter[] P, SideState[] S, int target) {
        SideState[] s = SideState.copy(S);
        return DuelCore.applyForm(P, s, 0, target);
    }

    private static SideState[] formed(Fighter[] P, SideState[] S, int target) {
        SideState[] s = SideState.copy(S);
        if (target > s[0].stage) DuelCore.applyForm(P, s, 0, target);
        return s;
    }

    private static SideState[] toArm(Fighter[] P, SideState[] S, int t, int target) {
        SideState[] s = formed(P, S, target);
        DuelCore.poisonTick(s);
        DuelCore.fxTick(P, s, t, -1);
        return s;
    }

    private static int[] powerIf(Fighter[] P, SideState[] S, int t, int seed, List<DuelCore.Arm> seq) {
        TurnResult r = DuelCore.resolveTurn(P, SideState.copy(S), t, seed, List.of(DuelBrain.sideSeq(seq, 0), DuelBrain.sideSeq(seq, 1)),
                new TurnOpt(false, false, -1, seq));
        return r.clash && r.pow != null && r.pow.length == 2 ? new int[]{(int) Math.round(r.pow[0] / 1000.0), (int) Math.round(r.pow[1] / 1000.0)} : null;
    }

    private static Now now(Mine mine, Pause p, int seed) {
        View view = p.view();
        Fighter[] P = view.P();
        int t = view.t();
        boolean form = p.form();
        boolean canArm = !form || p.lead() == 0;
        SideState[] shown = form ? formed(P, view.S(), p.target()) : view.S();
        SideState[] S = form && canArm ? toArm(P, view.S(), t, p.target()) : shown;
        List<DuelCore.Arm> seq = p.seq();
        List<String> opts = canArm ? DuelBrain.optsNow(P, S, 0, seq) : List.of();
        int left = S[0].mem;
        for (String c : DuelBrain.sideSeq(seq, 0)) left -= DuelCore.costNow(P, S, 0, c);
        List<Hand> hand = new ArrayList<>();
        for (String c : P[0].deck()) {
            boolean can = opts.contains(c);
            List<DuelCore.Arm> with = new ArrayList<>(seq);
            with.add(new DuelCore.Arm(0, c));
            String why = can ? null : whyNot(P, S, c, seq, left);
            if (!canArm && why != null && (why.equals("MEMORY") || why.equals("BLOCKED")) && DuelCore.usable(c, P[0].body())) why = "WAIT";
            Integer rest = "REST".equals(why) ? S[0].cdOf(c) : null;
            hand.add(new Hand(c, can, why, rest, DuelCore.costNow(P, S, 0, c), can ? powerIf(P, S, t, seed, with) : null,
                    can ? hint(P, S, t, seed, seq, with) : null));
        }
        List<int[]> pows = new ArrayList<>();
        for (int n = 0; n <= seq.size(); n++) pows.add(powerIf(P, S, t, seed, seq.subList(0, n)));
        int st = S[0].stage;
        boolean[] note = mine.formNote.get(t);
        Integer to = st >= P[0].grown() || st >= 2 ? null : st + 1;
        String block = form ? evoBlock(P, view.S(), st) : null;
        boolean evoCan = form && block == null;
        int evoCost = 0;
        int[] evoPow = null;
        if (to != null) {
            evoCost = view.S()[0].tune.freeEvo() ? 0 : P[0].evoCost()[st];
            if (form) {
                FormPay upTo = evoTo(P, view.S(), to);
                if (upTo.stage == to) {
                    FormPay upSt = evoTo(P, view.S(), st);
                    evoCost = upTo.pay + upTo.sc - (st > view.S()[0].stage ? upSt.pay + upSt.sc : 0);
                }
            }
            if (evoCan) evoPow = powerIf(P, canArm ? toArm(P, view.S(), t, to) : formed(P, view.S(), to), t, seed, seq);
        }
        String evoWhy = evoCan ? null : form ? block : to == null ? "MAXED" : note == null ? "WON_TURN" : note[1] ? "EVOLVED" : "KEPT";
        Evo evo = new Evo(to, evoCost, evoCan, evoWhy, evoPow);
        List<Object[]> seqOut = new ArrayList<>();
        for (DuelCore.Arm a : seq) seqOut.add(new Object[]{a.side(), a.card()});
        List<Object[]> steps = new ArrayList<>();
        if (!form) for (Event e : mine.events) if ("STEP".equals(e.kind()) && e.t() == t) steps.add(new Object[]{e.side(), e.card()});
        List<Status> status = List.of(statusOf(shown[0]), statusOf(shown[1]));
        String[] type = {P[0].types()[shown[0].stage], P[1].types()[shown[1].stage]};
        List<DuelEvent> start = form ? List.of() : mine.startOf.getOrDefault(t, List.of());
        int room = DuelCore.armRoom(P, S, 0);
        Integer armsLeft = room == Integer.MAX_VALUE ? null : Math.max(0, room - DuelBrain.sideSeq(seq, 0).size());
        return new Now(t, p.lead(), form, canArm, seqOut, steps, pows, !form && p.passEnds(), new int[]{shown[0].life, shown[1].life},
                new int[]{shown[0].mem, shown[1].mem}, new int[]{shown[0].stage, shown[1].stage}, type, status, left, start, hand, evo, armsLeft);
    }

    private static Status statusOf(SideState s) {
        return new Status(s.poison, s.rust, s.curse, s.ice);
    }

    private static String whyNot(Fighter[] P, SideState[] S, String id, List<DuelCore.Arm> seq, int left) {
        if (DuelBrain.sideSeq(seq, 0).contains(id)) return "ARMED";
        if (S[0].tune.locked(P[0].slotOf(id), S[0].stage)) return "LOCKED";
        if (DuelCore.alwaysOn(id) && DuelCore.autoOn(P, S, 0, id)) return "ALWAYS";
        if (S[0].burned.contains(id)) return "BURNED";
        if (!DuelCore.usable(id, P[0].body())) return "BLOCKED";
        if (S[0].cdOf(id) > 0) return "REST";
        if (DuelCore.spent(P, S, 0, id)) return "SPENT";
        if (DuelBrain.sideSeq(seq, 0).size() >= DuelCore.armRoom(P, S, 0)) return "LIMIT";
        if (DuelCore.costNow(P, S, 0, id) > left) return "MEMORY";
        return "BLOCKED";
    }

    private static Hint hint(Fighter[] P, SideState[] S, int t, int seed, List<DuelCore.Arm> seq, List<DuelCore.Arm> with) {
        Out b0 = out(P, S, t, seed, seq, 0), a0 = out(P, S, t, seed, with, 0);
        Out b1 = out(P, S, t, seed, seq, 1), a1 = out(P, S, t, seed, with, 1);
        int[] win = b0.foeLost != a0.foeLost ? new int[]{b0.foeLost, a0.foeLost} : null;
        int[] lose = b1.meLost != a1.meLost ? new int[]{b1.meLost, a1.meLost} : null;
        Integer poison = newer(Math.max(b0.foe.poison, b1.foe.poison), Math.max(a0.foe.poison, a1.foe.poison));
        Integer curse = newer(Math.max(b0.foe.curse, b1.foe.curse), Math.max(a0.foe.curse, a1.foe.curse));
        Integer rust = newer(Math.max(b0.foe.rust, b1.foe.rust), Math.max(a0.foe.rust, a1.foe.rust));
        Integer ice = newer(Math.max(b0.foe.ice, b1.foe.ice), Math.max(a0.foe.ice, a1.foe.ice));
        Boolean keep = b1.reverted && !a1.reverted ? Boolean.TRUE : null;
        if (win == null && lose == null && poison == null && curse == null && rust == null && ice == null && keep == null) return null;
        return new Hint(win, lose, poison, curse, rust, ice, keep);
    }

    private static Integer newer(int before, int after) {
        return after > before ? after : null;
    }

    private record Out(int meLost, int foeLost, Status foe, boolean reverted) {}

    private static Out out(Fighter[] P, SideState[] S, int t, int seed, List<DuelCore.Arm> seq, int force) {
        SideState[] s = SideState.copy(S);
        TurnResult r = DuelCore.resolveTurn(P, s, t, seed, List.of(DuelBrain.sideSeq(seq, 0), DuelBrain.sideSeq(seq, 1)), new TurnOpt(false, false, force, seq));
        return new Out(S[0].life - s[0].life, S[1].life - s[1].life, statusOf(s[1]), r.reverted && r.l == 0);
    }

    public static Move accept(Now now, String asked) {
        if (now == null || asked == null || asked.isBlank()) return null;
        String a = asked.trim();
        String up = a.toUpperCase(Locale.ROOT);
        int t = now.t();
        if (now.form()) {
            if (up.equals("EVOLVE")) return now.evo().can() ? new Move(t, Kind.EVOLVE, null) : null;
            if (up.equals("STAY")) return new Move(t, Kind.STAY, null);
            if (up.equals("PASS")) return now.canArm() && now.anyCard() ? new Move(t, Kind.PASS, null) : new Move(t, Kind.STAY, null);
            return now.canArmCard(a) ? new Move(t, Kind.ARM, a) : null;
        }
        if (up.equals("PASS")) return new Move(t, Kind.PASS, null);
        if (up.equals("EVOLVE") || up.equals("STAY")) return null;
        return now.canArmCard(a) ? new Move(t, Kind.ARM, a) : null;
    }
}
