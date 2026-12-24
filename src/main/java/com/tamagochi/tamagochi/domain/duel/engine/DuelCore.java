package com.tamagochi.tamagochi.domain.duel.engine;

import com.tamagochi.tamagochi.domain.duel.engine.DuelRules.CardRule;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class DuelCore {

    private DuelCore() {}

    static final String[] SKILLS = {"A", "B", "C"};
    static final String[] TOUCH = {"eraser", "ice", "roar"};
    static final String[] TYPE_CARDS = {"stA", "stB", "stC", "mirror"};

    public static boolean beats(String x, String y) {
        return ("B".equals(x) && "A".equals(y)) || ("A".equals(x) && "C".equals(y)) || ("C".equals(x) && "B".equals(y));
    }

    public static int rel(String a, String b) {
        return beats(a, b) ? 1 : (beats(b, a) ? -1 : 0);
    }

    static final Map<String, String> SKILL_LABELS = DuelRules.nullSafe(Map.of("A", "필살기", "B", "공격", "C", "방어"));

    public static boolean alwaysOn(String k) {
        CardRule c = DuelRules.card(k);
        return c.passive() || (c.cd() == 0 && c.max() == 0);
    }

    public static int cardCost(String k, String faction) {
        CardRule c = DuelRules.card(k);
        boolean off = faction != null && !faction.isEmpty() && faction.equals(c.f()) && c.c() >= DuelRules.DISCOUNT_FROM;
        return Math.max(0, c.c() - (off ? DuelRules.FACTION_DISCOUNT : 0));
    }

    public static boolean usable(String k, String body) {
        String b = DuelRules.card(k).body();
        return b == null || b.equals(body);
    }

    static double leakOf(int dst, boolean push, double pierce) {
        double g = DuelRules.GUARD_LEAK[dst];
        if (push) g = Math.max(g, DuelRules.card("push").p());
        return pierce != 0 ? Math.max(g, pierce) : g;
    }

    static SideState[] newState() {
        return new SideState[]{new SideState(), new SideState()};
    }

    static DuelFx fxNow(Fighter[] P, SideState[] S, int i) {
        return P[i].fxAt(S[i].stage);
    }

    static boolean proof(Fighter[] P, SideState[] S, int i, String status) {
        DuelFx f = fxNow(P, S, i);
        return DuelFx.is(f, "status-proof") && ("all".equals(f.status()) || status.equals(f.status()));
    }

    static boolean boosts(Fighter[] P, SideState[] S, int i, String id, String how) {
        DuelFx f = fxNow(P, S, i);
        return DuelFx.is(f, "sticker-boost") && how.equals(f.how()) && ("any".equals(f.sticker()) || id.equals(f.sticker()));
    }

    static int maxOf(Fighter[] P, SideState[] S, int i, String id) {
        CardRule c = DuelRules.card(id);
        return c.max() != 0 ? c.max() + (boosts(P, S, i, id, "max") ? 1 : 0) : 0;
    }

    static void sting(SideState x, int v) {
        x.life = Math.max(Math.min(1, x.life), x.life - v);
    }

    static int mend(SideState x, int v) {
        int h = Math.max(0, Math.min(v, DuelRules.START_LIFE - x.life));
        x.life += h;
        return h;
    }

    private static boolean isEvo(String id) {
        return "evo".equals(id) || "fusion".equals(id);
    }

    static String burnPick(Fighter[] P, SideState[] S, int i, DuelFx f, List<String> on) {
        List<String> d = P[i].deck();
        if (!"any".equals(f.sticker())) {
            return f.sticker() != null && !f.sticker().isEmpty() && d.contains(f.sticker()) && !S[i].burned.contains(f.sticker()) ? f.sticker() : null;
        }
        for (int k = d.size() - 1; k >= 0; k--) if (!isEvo(d.get(k)) && !S[i].burned.contains(d.get(k)) && !on.contains(d.get(k))) return d.get(k);
        for (int k = d.size() - 1; k >= 0; k--) if (!isEvo(d.get(k)) && !S[i].burned.contains(d.get(k))) return d.get(k);
        return null;
    }

    static int[] fxTick(Fighter[] P, SideState[] S, int t, int only) {
        int[] out = {0, 0};
        for (int i = 0; i < 2; i++) {
            if (only >= 0 && only != i) continue;
            DuelFx f = fxNow(P, S, i);
            SideState x = S[i];
            if (f == null || x.life <= 0) continue;
            if (f.is("regrow") && t + 1 >= f.nv() && x.life < DuelRules.START_LIFE) {
                out[i] = mend(x, f.xv());
                x.fxSeen[x.stage] = true;
            } else if (f.is("last-snack") && x.life < DuelRules.FX_LOW && !x.fxUsed[x.stage]) {
                out[i] = mend(x, f.xv());
                x.fxUsed[x.stage] = true;
                x.fxSeen[x.stage] = true;
            }
        }
        return out;
    }

    static boolean spent(Fighter[] P, SideState[] S, int i, String id) {
        int mx = maxOf(P, S, i, id);
        return mx != 0 && S[i].usedOf(id) >= mx;
    }

    static boolean ready(Fighter[] P, SideState[] S, int i, String id) {
        CardRule c = DuelRules.card(id);
        if (!usable(id, P[i].body()) || S[i].burned.contains(id)) return false;
        if (S[i].tune.slotLock() && S[i].tune.locked(P[i].slotOf(id), S[i].stage)) return false;
        return c.passive() || !(S[i].cdOf(id) > 0 || spent(P, S, i, id));
    }

    static int costNow(Fighter[] P, SideState[] S, int i, String id) {
        return alwaysOn(id) && S[i].paid.contains(id) ? 0 : cardCost(id, P[i].faction());
    }

    static boolean autoOn(Fighter[] P, SideState[] S, int i, String id) {
        return alwaysOn(id) && (S[i].paid.contains(id) || cardCost(id, P[i].faction()) == 0 || "shortcut".equals(id));
    }

    static List<String> choices(Fighter[] P, SideState[] S, int i) {
        List<String> out = new ArrayList<>();
        for (String id : P[i].deck()) if (ready(P, S, i, id) && !autoOn(P, S, i, id) && costNow(P, S, i, id) <= S[i].mem) out.add(id);
        return out;
    }

    static int armRoom(Fighter[] P, SideState[] S, int i) {
        if (S[i].tune.maxArms() <= 0) return Integer.MAX_VALUE;
        int auto = 0;
        for (String id : P[i].deck()) if (ready(P, S, i, id) && autoOn(P, S, i, id)) auto++;
        return Math.max(0, S[i].tune.maxArms() - auto);
    }

    record Armed(List<String> list, int left, List<Integer> at) {}

    static Armed armedList(Fighter[] P, SideState[] S, int i, List<String> arm) {
        int left = S[i].mem;
        List<String> a = new ArrayList<>();
        List<Integer> at = new ArrayList<>();
        List<String> deck = P[i].deck();
        int cap = S[i].tune.maxArms() > 0 ? S[i].tune.maxArms() : Integer.MAX_VALUE;
        for (int k = 0; k < deck.size(); k++) {
            String id = deck.get(k);
            if (ready(P, S, i, id) && autoOn(P, S, i, id) && a.size() < cap) {
                a.add(id);
                at.add(k);
            }
        }
        for (String id : arm) {
            int k = deck.indexOf(id);
            if (k < 0 || a.contains(id) || !ready(P, S, i, id) || autoOn(P, S, i, id) || a.size() >= cap) continue;
            int c = costNow(P, S, i, id);
            if (c > left) continue;
            left -= c;
            a.add(id);
            at.add(k);
        }
        return new Armed(a, left, at);
    }

    @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.ARRAY)
    @com.fasterxml.jackson.annotation.JsonPropertyOrder({"side", "card"})
    public record Arm(int side, String card) {}

    static List<Map<String, Integer>> posMap(Fighter[] P, List<List<String>> arms, List<Arm> order) {
        List<Arm> ord = order;
        if (ord == null) {
            ord = new ArrayList<>();
            for (int k = 0; k < 5; k++) for (int i = 0; i < 2; i++) if (k < arms.get(i).size()) ord.add(new Arm(i, arms.get(i).get(k)));
        }
        List<Map<String, Integer>> pos = List.of(new java.util.HashMap<>(), new java.util.HashMap<>());
        for (int i = 0; i < 2; i++) {
            List<String> d = P[i].deck();
            for (int k = 0; k < d.size(); k++) pos.get(i).put(d.get(k), -100 + k);
        }
        for (int k = 0; k < ord.size(); k++) pos.get(ord.get(k).side()).put(ord.get(k).card(), k);
        return pos;
    }

    static int leadOf(int t, int seed, int lastL, int prev) {
        if (t == 0 || prev < 0) return DuelRandom.roll(seed, 0, 0, DuelRules.LEAD_SALT, 2);
        if (lastL >= 0 && DuelRules.LEAD == DuelRules.Lead.LOSER) return lastL;
        if (lastL >= 0 && DuelRules.LEAD == DuelRules.Lead.WINNER) return 1 - lastL;
        return 1 - prev;
    }

    static void income(SideState[] S, int t, int lastL) {
        if (t == 0) return;
        for (int i = 0; i < 2; i++) S[i].mem = Math.min(DuelRules.MEM_CAP, S[i].mem + DuelRules.MEM_INCOME + (lastL == i ? DuelRules.MEM_LOSE_BONUS + S[i].tune.loseMem() : 0));
    }

    static final class FormPay {
        int from, stage, pay, sc, bounce, bounceOff, heal;
        boolean cut, isShort;
    }

    static FormPay applyForm(Fighter[] P, SideState[] S, int i, int target) {
        SideState x = S[i];
        int[] ec = P[i].evoCost();
        FormPay out = new FormPay();
        out.from = x.stage;
        out.stage = x.stage;
        if (target < x.stage) {
            x.stage = target;
            out.stage = target;
            return out;
        }
        double shortP = DuelRules.card("shortcut").p();
        int rebought = 0;
        while (x.stage < target) {
            int c = ec[x.stage], first = 0;
            boolean cutNow = false;
            DuelFx fn = P[i].fxAt(x.stage + 1);
            int full = c;
            int off = DuelFx.is(fn, "bounce-back") && x.stage + 1 <= x.reached ? fn.xv() : 0;
            if (x.shortOn && x.stage + 1 <= x.reached && P[i].deck().contains("shortcut")) {
                int half = Math.max(1, (int) Math.round(c * shortP) - off), f0 = x.paid.contains("shortcut") ? 0 : cardCost("shortcut", P[i].faction());
                if (half + f0 <= x.mem) {
                    c = half;
                    first = f0;
                    cutNow = true;
                }
            }
            if (off != 0 && !cutNow) c = Math.max(1, c - off);
            if (!cutNow && x.tune.rebuy() && x.stage + 1 <= x.reached) {
                c = rebought < x.tune.freeSteps() ? 0 : (int) Math.round(c * x.tune.rebuyPct() / 100.0);
                rebought++;
            }
            if (x.tune.freeEvo()) {
                c = 0;
                first = 0;
                cutNow = false;
                off = 0;
            }
            if (c + first > x.mem) break;
            x.mem -= c + first;
            out.pay += c;
            out.sc += first;
            x.stage++;
            if (cutNow) {
                out.cut = true;
                x.paid.add("shortcut");
                x.seen.add("shortcut");
            }
            if (off != 0) {
                out.bounce++;
                out.bounceOff += (cutNow ? Math.max(1, (int) Math.round(full * shortP)) : full) - c;
                x.fxSeen[x.stage] = true;
            }
            if (DuelFx.is(fn, "evo-heal") && !x.fxUsed[x.stage] && x.life < DuelRules.START_LIFE) {
                out.heal += mend(x, fn.xv());
                x.fxUsed[x.stage] = true;
                x.fxSeen[x.stage] = true;
            }
        }
        if (x.stage > x.reached) x.reached = x.stage;
        out.stage = x.stage;
        out.isShort = x.stage < target;
        return out;
    }

    static boolean[] poisonTick(SideState[] S) {
        boolean[] hit = {false, false};
        int p = (int) (double) DuelRules.card("poison").p();
        for (int i = 0; i < 2; i++) {
            S[i].tick = 0;
            if (S[i].poison > 0) {
                S[i].life -= p;
                S[i].poison--;
                S[i].tick = 1;
                hit[i] = true;
            }
        }
        return hit;
    }

    static List<DuelSlot> slotsOf(Fighter[] P, SideState[] S, int i) {
        List<DuelSlot> out = new ArrayList<>();
        for (String id : P[i].deck()) {
            if (!usable(id, P[i].body())) out.add(DuelSlot.of("unusable"));
            else if (S[i].burned.contains(id)) out.add(DuelSlot.of("burned"));
            else if (alwaysOn(id)) out.add(DuelSlot.of(autoOn(P, S, i, id) ? "always" : "on"));
            else if (spent(P, S, i, id)) out.add(DuelSlot.of("spent"));
            else if (S[i].cdOf(id) > 0) out.add(new DuelSlot("rest", S[i].cdOf(id), null));
            else out.add(DuelSlot.of("on"));
        }
        return out;
    }

    record TurnOpt(boolean log, boolean noLuck, int force, List<Arm> order) {}

    static final class TurnRecordRaw {
        List<DuelEvent> events;
        List<List<DuelSlot>> slots;
        String[] skill, skillFrom;
        boolean[] zeroed, halved, unblocked;
    }

    static final class TurnResult {
        int w, l, lost, mul;
        boolean clash, kept, reverted;
        long[] pow;
        String[] ty, sk;
        int[] st;
        boolean[] fus;
        List<String> note;
        List<List<String>> fired, lit, on;
        int[] spend, limited, memAt;
        String[] fx;
        int[] reply;
        List<List<String>> answered;
        TurnRecordRaw rec;
    }

    static TurnResult resolveTurn(Fighter[] P, SideState[] S, int t, int seed, List<List<String>> arms, TurnOpt opt) {
        return new Turn(P, S, t, seed, opt).run(arms, opt.order());
    }

    private static final class Vals {
        Set<String> has;
        boolean fus;
        int stage;
        boolean cursed;
        DuelFx fx;
    }

    private static final class Turn {
        final Fighter[] P;
        final SideState[] S;
        final int t, seed;
        final boolean log, noLuck;
        final int force;
        final List<String> note = new ArrayList<>();
        final List<DuelEvent> events = new ArrayList<>();
        final Vals[] V = new Vals[2];
        final List<List<String>> fired = List.of(new ArrayList<>(), new ArrayList<>());
        final List<List<String>> lit = List.of(new ArrayList<>(), new ArrayList<>());
        final List<List<String>> named = List.of(new ArrayList<>(), new ArrayList<>());
        final DuelFx[] FX = new DuelFx[2];
        final boolean[] fxOn = {false, false};
        final String[] burn = {null, null};
        String[] SK, TY;

        Turn(Fighter[] P, SideState[] S, int t, int seed, TurnOpt opt) {
            this.P = P;
            this.S = S;
            this.t = t;
            this.seed = seed;
            this.log = opt.log();
            this.noLuck = opt.noLuck();
            this.force = opt.force();
        }

        DuelEvent ev(int side, String effect) {
            DuelEvent e = new DuelEvent(side, effect);
            if (log) events.add(e);
            return e;
        }

        DuelEvent fxSay(int k, String text) {
            fxOn[k] = true;
            if (log) note.add((k == 0 ? "효과 " : "상대 효과 ") + DuelEffects.fxName(FX[k].t()) + (text == null ? "" : ": " + text));
            return ev(k, "fx").fx(FX[k].t());
        }

        int mul;
        List<List<String>> L, E;
        List<List<Integer>> at;
        int[] left, memAt;
        final List<List<Integer>> blocked = List.of(new ArrayList<>(), new ArrayList<>());
        List<List<DuelSlot>> view;
        final boolean[] iceTouch = {false, false};
        String[] SKT, SK0;
        final boolean[] dizzy = {false, false};
        int w, l, lost, sl = -1;
        long[] pw = {0, 0};
        boolean kept;
        int[] spend, limited;
        List<Map<String, Integer>> pos;
        final int[] reply = {0, 0};
        final List<List<String>> answered = List.of(new ArrayList<>(), new ArrayList<>());
        List<Arm> order;
        List<List<String>> arms;

        private void countReply(int i, String k) {
            reply[i]++;
            if (!answered.get(i).contains(k)) answered.get(i).add(k);
        }

        TurnResult run(List<List<String>> arms, List<Arm> order) {
            this.arms = arms;
            this.order = order;
            mul = 1 + Math.floorDiv(t, DuelRules.LAP);
            Armed[] A = {armedList(P, S, 0, arms.get(0)), armedList(P, S, 1, arms.get(1))};
            L = new ArrayList<>(List.of(A[0].list(), A[1].list()));
            at = new ArrayList<>(List.of(A[0].at(), A[1].at()));
            left = new int[]{A[0].left(), A[1].left()};
            view = log ? new ArrayList<>(List.of(new ArrayList<>(slotsOf(P, S, 0)), new ArrayList<>(slotsOf(P, S, 1)))) : null;
            FX[0] = fxNow(P, S, 0);
            FX[1] = fxNow(P, S, 1);
            seal();
            touchFoe();
            tool();
            valsAndCurse();
            types();
            skills();
            clash();
            statuses();
            viewSlots();
            pay();
            iceAndTick();
            return finish();
        }

        private void seal() {
            for (int i = 0; i < 2; i++) {
                int os = 1 - i;
                DuelFx fz = FX[i];
                String sealK = DuelFx.is(fz, "sticker-seal") ? fz.sticker()
                        : (DuelFx.is(fz, "body-lock") && P[os].body().equals(fz.body()) ? DuelEffects.BODY_STK.get(fz.body()) : null);
                int q = sealK != null ? L.get(os).indexOf(sealK) : -1;
                if (sealK != null && q >= 0) {
                    blocked.get(os).add(at.get(os).get(q));
                    List<String> nl = new ArrayList<>();
                    for (String id : L.get(os)) if (!id.equals(sealK)) nl.add(id);
                    L.set(os, nl);
                    List<Integer> na = new ArrayList<>(at.get(os));
                    na.remove(q);
                    at.set(os, na);
                    named.get(os).add(sealK);
                    fxSay(i, DuelRules.cardName(sealK) + " 막음").target(sealK);
                }
            }
            E = new ArrayList<>(List.of(new ArrayList<>(L.get(0)), new ArrayList<>(L.get(1))));
            memAt = new int[]{S[0].mem, S[1].mem};
            pos = posMap(P, arms, order);
        }

        private void touchFoe() {
            List<Object[]> tch = new ArrayList<>();
            for (int i = 0; i < 2; i++) for (String k : TOUCH) if (L.get(i).contains(k)) tch.add(new Object[]{i, k, pos.get(i).get(k)});
            tch.sort((x, y) -> (Integer) y[2] - (Integer) x[2] != 0 ? (Integer) y[2] - (Integer) x[2] : (Integer) x[0] - (Integer) y[0]);
            for (Object[] e : tch) {
                int i = (Integer) e[0], p = (Integer) e[2], o = 1 - i;
                String k = (String) e[1];
                List<String> Lo = L.get(o);
                boolean safe = (!Lo.isEmpty() && "fusion".equals(Lo.get(0))) || Lo.contains("glide");
                if (!E.get(i).contains(k)) continue;
                if (k.equals("eraser") && !safe) {
                    String e0 = aim(o, p, false);
                    if (e0 == null && !Lo.isEmpty()) ev(i, "eraseHeld").card("eraser").target("evo");
                    if (e0 != null) {
                        fired.get(i).add("eraser");
                        E.get(o).remove(e0);
                        named.get(o).add(e0);
                        int pe = pos.get(o).get(e0);
                        if (pe >= 0 && pe < p) countReply(i, "eraser");
                        blocked.get(o).add(at.get(o).get(Lo.indexOf(e0)));
                        ev(i, "erase").card("eraser").target(e0);
                        if (log) note.add(i == 0 ? "지우개: 상대의 " + DuelRules.cardName(e0) + " 지움" : "내 " + DuelRules.cardName(e0) + " 지워짐");
                    }
                }
                if (k.equals("ice") && !safe && !P[o].fam().equals(DuelRules.IMMUNE.get("ice"))) {
                    String tg = aim(o, p, true);
                    if (tg != null && proof(P, S, o, "ice")) {
                        tg = null;
                        fxSay(o, "얼지 않음").status("ice");
                    }
                    if (tg != null) {
                        fired.get(i).add("ice");
                        E.get(o).remove(tg);
                        S[o].cd.put(tg, Math.max(S[o].cdOf(tg), DuelRules.ICE_REST));
                        S[o].ice = DuelRules.ICE_REST;
                        named.get(o).add(tg);
                        int pt = pos.get(o).get(tg);
                        if (pt >= 0 && pt < p) countReply(i, "ice");
                        blocked.get(o).add(at.get(o).get(Lo.indexOf(tg)));
                        ev(i, "freeze").card("ice").target(tg);
                        if (log) note.add(i == 0 ? "얼음: 상대의 " + DuelRules.cardName(tg) + " 얼림" : "내 " + DuelRules.cardName(tg) + " 얼어붙음");
                    }
                }
                if (k.equals("roar") && t < DuelRules.card("roar").p() && !(!Lo.isEmpty() && "fusion".equals(Lo.get(0)))) {
                    List<String> offs = new ArrayList<>();
                    for (String id : E.get(o)) if (alwaysOn(id) && !"glide".equals(id)) offs.add(id);
                    if (!offs.isEmpty()) {
                        fired.get(i).add("roar");
                        for (String id : offs) {
                            E.get(o).remove(id);
                            blocked.get(o).add(at.get(o).get(Lo.indexOf(id)));
                        }
                        ev(i, "roar").card("roar").amount(offs.size());
                        if (log) note.add(i == 0 ? "쿵쿵 포효: 상대의 붙어 있는 계책 " + offs.size() + "장을 끔" : "상대의 쿵쿵 포효: 내 붙어 있는 계책 " + offs.size() + "장이 꺼짐");
                    }
                }
            }
        }

        private String aim(int o, int p, boolean ice) {
            String b = null, a = null;
            int bp = Integer.MIN_VALUE, ap = Integer.MAX_VALUE;
            for (String id : E.get(o)) {
                if (ice ? DuelRules.card(id).passive() : "evo".equals(id)) continue;
                int pq = pos.get(o).get(id);
                if (pq < p) {
                    if (pq > bp) {
                        bp = pq;
                        b = id;
                    }
                } else if (pq < ap) {
                    ap = pq;
                    a = id;
                }
            }
            return b != null ? b : a;
        }

        private void tool() {
            for (int i = 0; i < 2; i++) {
                if (!E.get(i).contains("tool")) continue;
                List<String> dk = P[i].deck();
                String pk = null;
                int pkK = -1, pcost = -1;
                for (int k2 = 0; k2 < dk.size(); k2++) {
                    String id3 = dk.get(k2);
                    CardRule c3 = DuelRules.card(id3);
                    if (id3.equals("tool") || id3.equals("eraser") || id3.equals("ice") || id3.equals("roar") || c3.passive() || !usable(id3, P[i].body()) || L.get(i).contains(id3)) continue;
                    if (!(S[i].cdOf(id3) > 0) || spent(P, S, i, id3) || S[i].burned.contains(id3)) continue;
                    int cc = cardCost(id3, P[i].faction());
                    if (cc > left[i]) continue;
                    if (cc > pcost) {
                        pcost = cc;
                        pk = id3;
                        pkK = k2;
                    }
                }
                if (pk != null) {
                    String woke = pk;
                    List<String> keepE = E.get(i), ne = new ArrayList<>();
                    pos.get(i).put(woke, pos.get(i).get("tool"));
                    S[i].cd.put(woke, 0);
                    left[i] -= pcost;
                    for (String id : dk) if (keepE.contains(id) || id.equals(woke)) ne.add(id);
                    E.set(i, ne);
                    fired.get(i).add("tool");
                    named.get(i).add(woke);
                    if (log) view.get(i).set(pkK, DuelSlot.of("on"));
                    ev(i, "wake").card("tool").target(woke);
                    if (log) note.add((i == 0 ? "도구 쓰기: " : "상대의 도구 쓰기: ") + DuelRules.cardName(woke) + " 깨움");
                }
            }
        }

        private void valsAndCurse() {
            for (int i = 0; i < 2; i++) {
                Vals v = new Vals();
                v.has = new HashSet<>(E.get(i));
                v.fus = !E.get(i).isEmpty() && "fusion".equals(E.get(i).get(0));
                v.stage = v.fus ? 2 : S[i].stage;
                v.fx = FX[i];
                V[i] = v;
            }
            for (int i = 0; i < 2; i++) {
                int o2 = 1 - i;
                V[i].cursed = S[i].curse > 0;
                boolean comes = V[o2].has.contains("curse") && !P[i].fam().equals(DuelRules.IMMUNE.get("curse"));
                if (comes && proof(P, S, i, "curse")) fxSay(i, "저주에 안 걸림").status("curse");
                else if (comes) {
                    V[i].cursed = true;
                    fired.get(o2).add("curse");
                    ev(o2, "curse").card("curse");
                    if (log) note.add(o2 == 0 ? "저주" : "저주에 걸림");
                }
            }
        }

        private void types() {
            String[] TB0 = {P[0].types()[V[0].stage], P[1].types()[V[1].stage]}, TB = TB0.clone();
            for (int i = 0; i < 2; i++) {
                DuelFx fs = V[i].fx;
                if (DuelFx.is(fs, "type-shift") && ("first".equals(fs.when()) ? t == 0 : S[i].life < (fs.low() != null && fs.low() != 0 ? fs.low() : DuelRules.FX_LOW))) {
                    String to = "same".equals(fs.type()) ? TB0[1 - i] : ("beat".equals(fs.type()) ? DuelEffects.BEAT_OF.get(TB0[1 - i]) : DuelEffects.TYPE_KEY.get(fs.type()));
                    if (!to.equals(TB[i])) {
                        TB[i] = to;
                        fxSay(i, null).type(to);
                    }
                }
            }
            TY = TB.clone();
            List<Object[]> tys = new ArrayList<>();
            for (int i = 0; i < 2; i++) for (String k : TYPE_CARDS) if (V[i].has.contains(k)) tys.add(new Object[]{i, k, pos.get(i).get(k)});
            tys.sort((x, y) -> (Integer) x[2] - (Integer) y[2] != 0 ? (Integer) x[2] - (Integer) y[2] : (Integer) x[0] - (Integer) y[0]);
            boolean[] moved = {false, false};
            for (Object[] e : tys) {
                int i = (Integer) e[0], o = 1 - i;
                String k = (String) e[1];
                boolean hit = false;
                if (k.equals("mirror")) {
                    if (rel(TY[i], TY[o]) < 0) {
                        String tm = TY[i];
                        TY[i] = TY[o];
                        TY[o] = tm;
                        hit = true;
                        ev(i, "mirror").card("mirror").type(TY[i]);
                        if (log) note.add(i == 0 ? "거울: 타입을 맞바꿈" : "상대의 거울: 타입이 맞바뀜");
                    }
                } else if (rel(DuelRules.card(k).to(), TY[o]) > rel(TY[i], TY[o])) {
                    TY[i] = DuelRules.card(k).to();
                    hit = true;
                    ev(i, "stance").card(k).type(TY[i]);
                    if (log) note.add((i == 0 ? "" : "상대의 ") + DuelRules.cardName(k));
                }
                if (hit) {
                    fired.get(i).add(k);
                    if (moved[o]) countReply(i, k);
                    moved[i] = true;
                }
            }
        }

        private void skills() {
            SKT = new String[]{TY[1], TY[0]};
            SK0 = SKT.clone();
            for (int i = 0; i < 2; i++) {
                int oc = 1 - i;
                boolean conf = V[i].has.contains("confuse") && rel(TY[i], TY[oc]) < 0;
                if (conf && proof(P, S, oc, "chaos")) fxSay(oc, "헷갈리지 않음").status("chaos");
                else if (conf) {
                    SK0[oc] = noLuck ? "B" : SKILLS[DuelRandom.roll(seed, t, oc, DuelRules.CONFUSE_SALT, 3)];
                    dizzy[oc] = true;
                    fired.get(i).add("confuse");
                    ev(i, "confuse").card("confuse").type(SK0[oc]);
                    if (log) note.add((i == 0 ? "혼란 가루: 상대가 " : "상대의 혼란 가루: 내가 ") + SKILL_LABELS.get(SK0[oc]));
                }
            }
            for (int i = 0; i < 2; i++) {
                if (S[i].chaos != 0) {
                    S[i].chaos = 0;
                    if (!dizzy[i]) {
                        SK0[i] = noLuck ? "B" : SKILLS[DuelRandom.roll(seed, t, i, DuelRules.CONFUSE_SALT, 3)];
                        dizzy[i] = true;
                        ev(i, "chaos").type(SK0[i]);
                        if (log) note.add((i == 0 ? "카오스: 내가 " : "카오스: 상대가 ") + SKILL_LABELS.get(SK0[i]));
                    }
                }
                DuelFx fk = V[i].fx;
                if (DuelFx.is(fk, "fav-skill") && !dizzy[i] && ("first".equals(fk.when()) ? t == 0 : (S[i].life < DuelRules.FX_LOW && !S[i].fxUsed[V[i].stage]))) {
                    if (!"first".equals(fk.when())) S[i].fxUsed[V[i].stage] = true;
                    if (!SK0[i].equals(fk.skill())) {
                        SK0[i] = fk.skill();
                        fxSay(i, SKILL_LABELS.get(fk.skill())).type(fk.skill());
                    }
                }
            }
            SK = SK0.clone();
            for (int i = 0; i < 2; i++) {
                final int ii = i, oo = 1 - i;
                Skills sv0 = P[i].sv()[V[i].stage];
                if (dizzy[i]) continue;
                java.util.function.Function<String, Double> eff = k -> {
                    if (k.equals("A") && SK0[oo].equals("C") && !P[oo].noZero()) return sv0.A() * leakOf(V[oo].stage, V[ii].has.contains("push"), DuelEffects.pierceOf(V[ii].fx));
                    return sv0.get(k) * (k.equals("C") && P[ii].noZero() ? DuelRules.NO_ZERO_BONUS : 1);
                };
                String cur = SK0[i];
                double curE = eff.apply(cur);
                String pickK = null;
                if (V[i].has.contains("skC") && !cur.equals("C") && SK0[oo].equals("A") && (!P[i].noZero() || eff.apply("C") > curE)) pickK = "skC";
                else if (!(cur.equals("C") && SK0[oo].equals("A") && !P[i].noZero())) {
                    double bestE = curE;
                    for (String k : new String[]{"skA", "skB"}) {
                        if (V[i].has.contains(k) && !DuelRules.card(k).sk().equals(cur)) {
                            double e = eff.apply(DuelRules.card(k).sk());
                            if (e > bestE) {
                                bestE = e;
                                pickK = k;
                            }
                        }
                    }
                }
                if (pickK != null) {
                    SK[i] = DuelRules.card(pickK).sk();
                    fired.get(i).add(pickK);
                    if (log) note.add((i == 0 ? "" : "상대의 ") + DuelRules.cardName(pickK));
                }
            }
            for (int i = 0; i < 2; i++) {
                if (!SK[i].equals(SK0[i])) {
                    DuelEvent e = ev(i, "skillSwap").card("sk" + SK[i]).type(SK[i]);
                    e.zero = SK[i].equals("C") && SK[1 - i].equals("A") && !P[i].noZero()
                            && leakOf(V[i].stage, V[1 - i].has.contains("push"), DuelEffects.pierceOf(V[1 - i].fx)) == 0;
                }
            }
        }

        private void clash() {
            if (V[0].has.contains("slide") && !V[0].fus && V[1].stage > V[0].stage) sl = 0;
            else if (V[1].has.contains("slide") && !V[1].fus && V[0].stage > V[1].stage) sl = 1;
            if (sl >= 0) {
                l = sl;
                w = 1 - sl;
                fired.get(sl).add("slide");
                ev(sl, "slide").card("slide");
                if (log) note.add(sl == 0 ? "미끄러지기: 잃지 않고 빠짐" : "상대가 미끄러져 빠짐");
            } else {
                String[] cand = {null, null};
                for (int i = 0; i < 2; i++) if (DuelFx.is(V[i].fx, "sticker-burn") && !S[i].fxUsed[V[i].stage]) cand[i] = burnPick(P, S, i, V[i].fx, E.get(i));
                if (cand[0] != null || cand[1] != null) {
                    long[] e0 = {pow(0, 0, 0, true), pow(1, 0, 0, true)};
                    String[] tryB = {null, null};
                    for (int i = 0; i < 2; i++) {
                        String ck = cand[i];
                        if (ck == null || !(i == 0 ? e0[0] < e0[1] : e0[1] <= e0[0])) continue;
                        boolean had = V[i].has.remove(ck);
                        burn[i] = ck;
                        long e1 = pow(i, 0, 0, true);
                        if (i == 0 ? e1 >= e0[1] : e1 > e0[0]) tryB[i] = ck;
                        else if (had) V[i].has.add(ck);
                        burn[i] = null;
                    }
                    for (int i = 0; i < 2; i++) {
                        String bk = tryB[i];
                        if (bk == null) continue;
                        burn[i] = bk;
                        S[i].burned.add(bk);
                        S[i].fxUsed[V[i].stage] = true;
                        named.get(i).add(bk);
                        fxSay(i, DuelRules.cardName(bk) + " 버림 +" + V[i].fx.x()).target(bk).amount(V[i].fx.x());
                    }
                }
                long[] est = {pow(0, 0, 0, true), pow(1, 0, 0, true)};
                boolean betOn = false;
                double betP = DuelRules.card("bet").p();
                for (int i = 0; i < 2; i++) {
                    if (V[i].has.contains("bet") && est[i] > est[1 - i]) {
                        betOn = true;
                        fired.get(i).add("bet");
                        ev(i, "bet").card("bet").amount((int) betP);
                        if (log) note.add(i == 0 ? "한 판 걸기" : "상대의 한 판 걸기");
                    }
                }
                pw = new long[]{pow(0, 0, 0, false), pow(1, 0, 0, false)};
                w = force < 0 ? (pw[0] >= pw[1] ? 0 : 1) : force;
                l = 1 - w;
                if (V[l].has.contains("summon")) {
                    fired.get(l).add("summon");
                    boolean won = pow(l, DuelRules.SUMMON_SALT, DuelRules.SUMMON_POWER, false) >= pow(w, DuelRules.SUMMON_SALT, 0, false);
                    ev(l, "summon").card("summon").flipped(won);
                    if (log) note.add(l == 0 ? (won ? "소환: 선대가 뒤집음" : "소환: 선대도 짐") : (won ? "상대의 소환에 뒤집힘" : "상대의 소환을 막음"));
                    if (won) {
                        w = l;
                        l = 1 - w;
                    }
                }
                losses(betOn);
            }
        }

        private void losses(boolean betOn) {
            double betP = DuelRules.card("bet").p();
            {
                int[] lpRow = P[l].lp();
                int rustP = (int) (double) DuelRules.card("rust").p();
                lost = (V[w].fus ? Math.max(lpRow[0], Math.max(lpRow[1], lpRow[2])) : lpRow[V[w].stage]) * mul + rustP * S[l].rust;
                if (V[w].has.contains("shadow")) {
                    int sp = (int) (double) DuelRules.card("shadow").p();
                    lost += sp;
                    fired.get(w).add("shadow");
                    ev(w, "shadow").card("shadow").amount(sp);
                    if (log) note.add(w == 0 ? "그림자 +" + sp : "상대의 그림자 +" + sp);
                }
                DuelFx fw = V[w].fx, fl = V[l].fx;
                if (DuelFx.is(fw, "first-strike") && t == 0) {
                    lost += fw.xv();
                    fxSay(w, "+" + fw.x()).amount(fw.x());
                }
                if (DuelFx.is(fw, "region-rival") && java.util.Objects.equals(P[l].regionOf(V[l].stage), fw.region())) {
                    lost += fw.xv();
                    fxSay(w, "+" + fw.x()).amount(fw.x());
                }
                if (V[w].has.contains("collector")) {
                    int ns = (S[l].tick != 0 || S[l].poison > 0 ? 1 : 0) + (S[l].rust > 0 ? 1 : 0) + (V[l].cursed ? 1 : 0) + (S[l].ice > 0 ? 1 : 0);
                    CardRule col = DuelRules.card("collector");
                    if (ns >= col.need()) {
                        int cp = (int) (double) col.p();
                        lost += cp;
                        lit.get(w).add("collector");
                        ev(w, "collector").card("collector").amount(cp);
                        if (log) note.add(w == 0 ? "수집가 +" + cp : "상대의 수집가 +" + cp);
                    }
                }
                if (betOn) lost = (int) Math.round(lost * betP);
                if (V[l].has.contains("border")) {
                    int full = lost;
                    lost = Math.max(DuelRules.BORDER_FLOOR, lost - (int) (double) DuelRules.card("border").p());
                    if (full > lost) {
                        lit.get(l).add("border");
                        ev(l, "border").card("border").amount(full - lost);
                    }
                    if (log && l == 0) note.add("테두리");
                }
                int soft = DuelFx.is(fl, "soft-fall") ? fl.xv() : (DuelFx.is(fl, "fam-shield") && java.util.Objects.equals(P[w].famOf(V[w].stage), fl.family()) ? fl.xv() : 0);
                if (soft != 0) {
                    int full2 = lost;
                    lost = Math.max(Math.min(lost, DuelRules.FX_FLOOR), lost - soft);
                    if (full2 > lost) fxSay(l, "-" + (full2 - lost)).amount(full2 - lost);
                }
                if (V[l].fus) {
                    if (noLuck || DuelRandom.roll(seed, t, l, DuelRules.FUSION_SALT, 1000) < DuelRules.FUSION_BELOW) {
                        S[w].life -= DuelRules.FUSION_WINNER_LOSS;
                        ev(l, "fusionDice").card("fusion").amount(DuelRules.FUSION_WINNER_LOSS).flipped(true);
                        if (log) note.add("합체 주사위: 이긴 쪽 -" + DuelRules.FUSION_WINNER_LOSS);
                    } else {
                        lost += DuelRules.FUSION_EXTRA_LOSS;
                        ev(l, "fusionDice").card("fusion").amount(DuelRules.FUSION_EXTRA_LOSS).flipped(false);
                    }
                }
                if (lost > 0 && V[l].has.contains("hold") && S[l].stage > 0) {
                    kept = true;
                    lost = Math.max(1, (int) Math.round(lost * DuelRules.card("hold").p()));
                    fired.get(l).add("hold");
                    ev(l, "hold").card("hold");
                    if (log) note.add(l == 0 ? "버티기: 낙서로 돌아가지 않음" : "상대의 버티기");
                }
                S[l].life -= lost;
                if (V[w].has.contains("sip") && lost > 0) {
                    int heal = (int) Math.min(Math.floor(lost * DuelRules.card("sip").p()), DuelRules.START_LIFE - S[w].life);
                    if (heal > 0) {
                        S[w].life += heal;
                        fired.get(w).add("sip");
                        ev(w, "sip").card("sip").amount(heal);
                        if (log) note.add(w == 0 ? "쪽쪽 +" + heal : "상대의 쪽쪽 +" + heal);
                    }
                }
                if (lost > 0 && DuelFx.is(fw, "win-heal")) {
                    int h1 = mend(S[w], fw.xv());
                    if (h1 > 0) fxSay(w, "+" + h1).amount(h1);
                }
                if (lost > 0 && DuelFx.is(fw, "stage-bane")
                        && ("up".equals(fw.stage()) ? V[l].stage > V[w].stage : V[l].stage == DuelEffects.STAGE_KEY.getOrDefault(fw.stage(), -1))) {
                    int h2 = mend(S[w], fw.xv());
                    if (h2 > 0) fxSay(w, "+" + h2).amount(h2);
                }
                if (lost > 0 && DuelFx.is(fl, "thorns")) {
                    sting(S[w], fl.xv());
                    fxSay(l, "상대 -" + fl.x()).amount(fl.x());
                }
                for (int i = 0; i < 2; i++) {
                    DuelFx fc = V[i].fx;
                    if (DuelFx.is(fc, "counter") && SK[i].equals("C") && SK[1 - i].equals("A") && !P[i].noZero()) {
                        sting(S[1 - i], fc.xv());
                        fxSay(i, "상대 -" + fc.x()).amount(fc.x());
                    }
                }
            }
        }

        private void statuses() {
            for (int i = 0; i < 2; i++) {
                int o3 = 1 - i;
                boolean poisonGo = V[i].has.contains("poison") && !P[o3].fam().equals(DuelRules.IMMUNE.get("poison"));
                if (poisonGo && proof(P, S, o3, "poison")) fxSay(o3, "독에 안 걸림").status("poison");
                else if (poisonGo) {
                    S[o3].poison = DuelRules.POISON_TURNS;
                    fired.get(i).add("poison");
                    ev(i, "poison").card("poison");
                    if (log) note.add(i == 0 ? "독" : "독에 걸림");
                }
                boolean rustGo = V[i].has.contains("rust") && !P[o3].fam().equals(DuelRules.IMMUNE.get("rust")) && S[o3].rust < DuelRules.RUST_MAX;
                if (rustGo && proof(P, S, o3, "rust")) fxSay(o3, "부식에 안 걸림").status("rust");
                else if (rustGo) {
                    S[o3].rust++;
                    fired.get(i).add("rust");
                    ev(i, "rust").card("rust").amount(S[o3].rust);
                    if (log) note.add(i == 0 ? "부식 " + S[o3].rust + "겹" : "부식 " + S[o3].rust + "겹에 걸림");
                }
                if (fired.get(i).contains("curse")) S[o3].curse = DuelRules.CURSE_TURNS;
                DuelFx ft = V[i].fx;
                if (DuelFx.is(ft, "status-touch") && ("first".equals(ft.when()) ? t == 0 : (sl < 0 && lost > 0 && ("win".equals(ft.when()) ? w == i : l == i)))) {
                    String st = ft.status();
                    boolean imm = DuelRules.IMMUNE.containsKey(st) && P[o3].fam().equals(DuelRules.IMMUNE.get(st));
                    if (imm) {
                    } else if (proof(P, S, o3, st)) fxSay(o3, "안 걸림").status(st);
                    else if (st.equals("poison")) {
                        S[o3].poison = ft.turns() != null && ft.turns() != 0 ? ft.turns() : DuelRules.POISON_TURNS;
                        fxSay(i, "독").status(st);
                    } else if (st.equals("rust")) {
                        if (S[o3].rust < DuelRules.RUST_MAX) {
                            S[o3].rust++;
                            fxSay(i, "부식 " + S[o3].rust + "겹").status(st).amount(S[o3].rust);
                        }
                    } else if (st.equals("curse")) {
                        S[o3].curse = ft.turns() != null && ft.turns() != 0 ? ft.turns() + 1 : DuelRules.CURSE_TURNS;
                        fxSay(i, "저주").status(st);
                    } else if (st.equals("ice")) {
                        iceTouch[o3] = true;
                    } else if (st.equals("chaos")) {
                        S[o3].chaos = 1;
                        fxSay(i, "카오스").status(st);
                    }
                }
            }
        }

        private void viewSlots() {
            if (log) {
                for (int i = 0; i < 2; i++) {
                    List<String> deck = P[i].deck();
                    for (int k = 0; k < deck.size(); k++) {
                        String id = deck.get(k);
                        DuelSlot s = view.get(i).get(k);
                        if (S[i].burned.contains(id) && id.equals(burn[i])) {
                            view.get(i).set(k, new DuelSlot("burned", null, true));
                            continue;
                        }
                        if (!s.state().equals("on") && !s.state().equals("always")) continue;
                        if (blocked.get(i).contains(k)) view.get(i).set(k, DuelSlot.of("blocked"));
                        else if (fired.get(i).contains(id) || lit.get(i).contains(id)) view.get(i).set(k, s.lit());
                    }
                }
            }
        }

        private void pay() {
            spend = new int[]{0, 0};
            limited = new int[]{0, 0};
            for (int i = 0; i < 2; i++) {
                Set<String> done = new HashSet<>();
                List<String> all = new ArrayList<>(fired.get(i));
                all.addAll(lit.get(i));
                for (String id : all) {
                    if (!done.add(id)) continue;
                    int c = costNow(P, S, i, id);
                    S[i].mem -= c;
                    spend[i] += c;
                    if (alwaysOn(id)) S[i].paid.add(id);
                    S[i].seen.add(id);
                }
                S[i].seen.addAll(named.get(i));
                for (String id : fired.get(i)) {
                    CardRule c = DuelRules.card(id);
                    if (c.passive()) continue;
                    boolean less = c.cd() > 0 && boosts(P, S, i, id, "cd");
                    S[i].used.put(id, S[i].usedOf(id) + 1);
                    S[i].cd.put(id, c.cd() + 1 - (less ? 1 : 0));
                    if (less) {
                        fxOn[i] = true;
                        ev(i, "fx").fx("sticker-boost").target(id).how("cd");
                    }
                    if (c.max() != 0) limited[i]++;
                    if (c.max() != 0 && S[i].usedOf(id) > c.max()) {
                        fxOn[i] = true;
                        ev(i, "fx").fx("sticker-boost").target(id).how("max");
                    }
                }
            }
        }

        private void iceAndTick() {
            for (int i = 0; i < 2; i++) {
                if (!iceTouch[i]) continue;
                List<String> deck = P[i].deck();
                for (int q9 = deck.size() - 1; q9 >= 0; q9--) {
                    String idq = deck.get(q9);
                    CardRule cq = DuelRules.card(idq);
                    if (cq.passive() || alwaysOn(idq) || !usable(idq, P[i].body()) || S[i].burned.contains(idq) || S[i].cdOf(idq) > 0 || spent(P, S, i, idq)) continue;
                    S[i].cd.put(idq, DuelRules.ICE_REST);
                    S[i].ice = DuelRules.ICE_REST;
                    S[i].seen.add(idq);
                    fxSay(1 - i, DuelRules.cardName(idq) + " 얼림").status("ice").target(idq);
                    break;
                }
            }
            for (int i = 0; i < 2; i++) {
                S[i].cd.replaceAll((k, v) -> v > 0 ? v - 1 : v);
                if (S[i].curse > 0) S[i].curse--;
                if (S[i].ice > 0) S[i].ice--;
                S[i].shortOn = V[i].has.contains("shortcut");
            }
        }

        private TurnResult finish() {
            if (sl < 0 && lost > 0 && DuelFx.is(V[l].fx, "doodle-dodge")) {
                int m0 = S[l].mem;
                S[l].mem = Math.min(DuelRules.MEM_CAP, S[l].mem + V[l].fx.xv());
                if (S[l].mem > m0) fxSay(l, "연필심 +" + (S[l].mem - m0)).amount(S[l].mem - m0);
            }
            for (int i = 0; i < 2; i++) if (fxOn[i] && FX[i] != null) S[i].fxSeen[S[i].stage] = true;
            boolean reverted = lost > 0 && !kept;
            if (reverted) S[l].stage = 0;
            TurnResult out = new TurnResult();
            out.w = w;
            out.l = l;
            out.lost = lost;
            out.clash = sl < 0;
            out.pow = pw;
            out.ty = TY;
            out.sk = SK;
            out.st = new int[]{V[0].stage, V[1].stage};
            out.fus = new boolean[]{V[0].fus, V[1].fus};
            out.mul = mul;
            out.note = note;
            out.fired = fired;
            out.lit = lit;
            out.on = L;
            out.spend = spend;
            out.limited = limited;
            out.kept = kept;
            out.reverted = reverted;
            out.memAt = memAt;
            out.reply = reply;
            out.answered = answered;
            out.fx = new String[]{fxOn[0] && FX[0] != null ? FX[0].t() : null, fxOn[1] && FX[1] != null ? FX[1].t() : null};
            if (log) {
                TurnRecordRaw rec = new TurnRecordRaw();
                rec.events = events;
                rec.slots = view;
                rec.skill = SK;
                rec.skillFrom = SKT;
                rec.zeroed = new boolean[2];
                rec.halved = new boolean[2];
                rec.unblocked = new boolean[2];
                for (int i = 0; i < 2; i++) {
                    boolean aGuard = SK[i].equals("A") && SK[1 - i].equals("C");
                    boolean guarded = aGuard && !P[1 - i].noZero();
                    double leak = leakOf(V[1 - i].stage, V[i].has.contains("push"), DuelEffects.pierceOf(V[i].fx));
                    rec.zeroed[i] = sl < 0 && guarded && leak == 0;
                    rec.halved[i] = sl < 0 && guarded && leak > 0;
                    rec.unblocked[i] = sl < 0 && aGuard && P[1 - i].noZero();
                }
                out.rec = rec;
            }
            return out;
        }

        long pow(int i, int salt, int base, boolean quiet) {
            int o = 1 - i;
            Vals v = V[i];
            boolean say = salt == 0 && !quiet;
            double p = base != 0 ? base : P[i].sv()[v.stage].get(SK[i]), m = 1;
            if (base == 0) {
                if (v.has.contains("giant") && V[o].stage > v.stage) {
                    p += DuelRules.card("giant").p();
                    if (say) {
                        fired.get(i).add("giant");
                        ev(i, "powerUp").card("giant");
                        if (log && i == 0) note.add("거인 사냥");
                    }
                }
                if (v.has.contains("blade") && S[i].life >= DuelRules.START_LIFE) {
                    p += DuelRules.card("blade").p();
                    if (say) {
                        lit.get(i).add("blade");
                        ev(i, "powerUp").card("blade");
                        if (log && i == 0) note.add("검기");
                    }
                }
                if (v.has.contains("glide")) {
                    p += DuelRules.card("glide").p();
                    if (say) {
                        lit.get(i).add("glide");
                        ev(i, "powerUp").card("glide");
                    }
                }
                if (v.has.contains("dash") && t < DuelRules.DASH_TURNS) {
                    p += DuelRules.card("dash").p();
                    if (say) {
                        lit.get(i).add("dash");
                        ev(i, "powerUp").card("dash");
                    }
                }
                if (v.has.contains("nemesis") && V[o].stage == 2) {
                    m *= DuelRules.card("nemesis").p();
                    if (say) {
                        fired.get(i).add("nemesis");
                        ev(i, "powerUp").card("nemesis");
                        if (log && i == 0) note.add("천적");
                    }
                }
                if (v.has.contains("triple") && v.stage == 2 && !v.fus) {
                    m *= DuelRules.card("triple").p();
                    if (say) {
                        lit.get(i).add("triple");
                        ev(i, "powerUp").card("triple");
                        if (log && i == 0) note.add("삼단 변신");
                    }
                }
                if (v.has.contains("scribble") && v.stage == 0 && !v.fus) {
                    m *= DuelRules.card("scribble").p();
                    if (say) {
                        lit.get(i).add("scribble");
                        ev(i, "powerUp").card("scribble");
                        if (log && i == 0) note.add("끄적끄적");
                    }
                }
                if (v.has.contains("lastStand") && S[i].life < DuelRules.card("lastStand").life()) {
                    p += DuelRules.card("lastStand").p();
                    if (say) {
                        lit.get(i).add("lastStand");
                        ev(i, "powerUp").card("lastStand");
                        if (log && i == 0) note.add("배수진");
                    }
                }
                if (v.has.contains("sameInk") && v.stage >= 1 && !v.fus && P[i].inkMatch() != 0) {
                    p += P[i].inkMatch() == 2 ? DuelRules.card("sameInk").p2() : DuelRules.card("sameInk").p();
                    if (say) {
                        lit.get(i).add("sameInk");
                        ev(i, "powerUp").card("sameInk");
                        if (log && i == 0) note.add("같은 색 덧칠");
                    }
                }
                DuelFx fo = V[o].fx, f = v.fx;
                if (DuelFx.is(fo, "sticker-damp")) {
                    double p0 = P[i].sv()[v.stage].get(SK[i]), up = p * m - p0;
                    if (up > 0) {
                        int[] r = DuelEffects.RATIO.get(fo.ratio());
                        p = p0 + up * r[0] / r[1];
                        m = 1;
                        if (say) fxSay(o, null);
                    }
                }
                if (f != null) {
                    switch (f.t()) {
                        case "fam-bane" -> {
                            if (java.util.Objects.equals(P[o].famOf(V[o].stage), f.family())) {
                                p += f.xv();
                                if (say) fxSay(i, "+" + f.x()).amount(f.x());
                            }
                        }
                        case "type-bane" -> {
                            if (TY[o].equals(DuelEffects.TYPE_KEY.get(f.type()))) {
                                p += f.xv();
                                if (say) fxSay(i, "+" + f.x()).amount(f.x());
                            }
                        }
                        case "sticker-buddy" -> {
                            if (P[i].deck().contains(f.sticker()) && usable(f.sticker(), P[i].body()) && !S[i].burned.contains(f.sticker())) {
                                p += f.xv();
                                if (say) fxSay(i, "+" + f.x()).amount(f.x()).target(f.sticker());
                            }
                        }
                        case "sticker-burn" -> {
                            if (burn[i] != null) p += f.xv();
                        }
                        case "coin-flip" -> {
                            if (noLuck || quiet) p += (double) (f.xv() - f.yv()) / 2;
                            else if (DuelRandom.roll(seed, t, i, DuelRules.FX_COIN_SALT, 2) == 0) {
                                p += f.xv();
                                if (say) fxSay(i, "앞면 +" + f.x()).amount(f.x());
                            } else {
                                p -= f.yv();
                                if (say) fxSay(i, "뒷면 -" + f.y()).amount(f.y()).flipped(true);
                            }
                        }
                        case "jackpot" -> {
                            if (noLuck || quiet) m *= 1 + (f.mult() - 1) * f.nv() / 10;
                            else if (DuelRandom.roll(seed, t, i, DuelRules.FX_JACK_SALT, 10) < f.nv()) {
                                m *= f.mult();
                                if (say) fxSay(i, "x" + DuelNumbers.js(f.mult())).amount(f.mult());
                            }
                        }
                        default -> { }
                    }
                }
            }
            if (v.cursed) m *= 1 - DuelRules.card("curse").p();
            String mySk = SK[i], opSk = SK[o];
            double half = 1;
            if (mySk.equals("A") && opSk.equals("C") && !P[o].noZero()) {
                half = leakOf(V[o].stage, v.has.contains("push"), DuelEffects.pierceOf(v.fx));
                if (half == 0) return 0;
                if (DuelEffects.pierceOf(v.fx) > leakOf(V[o].stage, v.has.contains("push"), 0) && say) fxSay(i, null);
                if (v.has.contains("push") && DuelRules.card("push").p() > DuelRules.GUARD_LEAK[V[o].stage] && say) {
                    lit.get(i).add("push");
                    ev(i, "pushThrough").card("push");
                    if (log) note.add(i == 0 ? "밀어붙이기" : "상대의 밀어붙이기");
                }
            }
            double tm = (mySk.equals("C") && P[i].noZero() ? DuelRules.NO_ZERO_BONUS : 1) * half;
            return Math.round(p * m * tm * (quiet || noLuck ? 1000 : DuelRandom.luck(seed, t, i, salt)));
        }
    }
}
