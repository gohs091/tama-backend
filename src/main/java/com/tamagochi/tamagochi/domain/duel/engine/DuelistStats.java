package com.tamagochi.tamagochi.domain.duel.engine;

import java.util.Arrays;
import java.util.List;

public final class DuelistStats {

    private DuelistStats() {}

    public static final String[] SKILL_KEYS = {"A", "B", "C"};

    public record GrowStats(double might, double weight, double speed) {
        public static final GrowStats ZERO = new GrowStats(0, 0, 0);
    }

    public record Profile(List<String> lineage, List<GrowStats> grown, boolean noZero) {
        public String ink1() {
            return lineage.get(0);
        }

        public String ink2() {
            return lineage.get(1);
        }
    }

    public record Stats(Skills[] sv, double[][] ink, String[] types, boolean noZero, int inkMatch, DuelFx[] fx, String[] inkFam, String[] inkRegion) {}

    public static double[][] inkShares(DuelInkTable table, String ink1, String ink2) {
        double[] add = {0, 0, 0};
        double[][] out = new double[3][];
        out[0] = new double[]{0, 0, 0};
        if (ink1 != null) share(table, ink1, add);
        out[1] = add.clone();
        if (ink2 != null) share(table, ink2, add);
        out[2] = add.clone();
        return out;
    }

    private static void share(DuelInkTable table, String id, double[] add) {
        DuelInkTable.InkSkill ink = table.skill(id);
        Integer g0 = ink == null ? null : DuelRules.SKILL_GRADE.get(ink.grade());
        int g = g0 == null ? DuelRules.SKILL_GRADE.get("COMMON") : g0;
        double[] w = ink == null ? new double[]{1.0 / 3, 1.0 / 3, 1.0 / 3} : new double[]{ink.a(), ink.b(), ink.c()};
        for (int k = 0; k < 3; k++) add[k] += g * DuelRules.INK_SCALE * w[k];
    }

    public static Skills[] skillVals(DuelInkTable table, String ink1, String ink2) {
        double[][] ink = inkShares(table, ink1, ink2);
        Skills[] out = new Skills[3];
        for (int st = 0; st < 3; st++) {
            double[] v = new double[3];
            for (int j = 0; j < 3; j++) v[j] = DuelRules.SKILL_BASE[st][j] + ink[st][j];
            if (st == 2 && ink1 != null && ink1.equals(ink2)) {
                int mx = indexOfMax(ink[2]), mn = indexOfMin(ink[2]);
                v[mx] += DuelRules.TWICE_UP;
                v[mn] -= DuelRules.TWICE_DOWN;
            }
            out[st] = new Skills((int) Math.round(v[0]), (int) Math.round(v[1]), (int) Math.round(v[2]));
        }
        return out;
    }

    public static Skills[] flatSkills() {
        Skills[] out = new Skills[3];
        for (int st = 0; st < 3; st++) out[st] = new Skills(DuelRules.SKILL_BASE[st][0], DuelRules.SKILL_BASE[st][1], DuelRules.SKILL_BASE[st][2]);
        return out;
    }

    public static String skillLean(double[] ink) {
        double t = ink[0] + ink[1] + ink[2];
        if (!(t > 0)) return "even";
        double[] s = {ink[0] / t, ink[1] / t, ink[2] / t};
        int k = indexOfMax(s);
        return s[k] > DuelRules.LEAN ? SKILL_KEYS[k] : "even";
    }

    public static int[] lostPoints(double[] ink) {
        return DuelRules.LOST_POINTS.get(skillLean(ink)).clone();
    }

    public static String typeOf(DuelInkTable table, String inkId, GrowStats stats) {
        DuelInkTable.InkSkill ink = table.skill(inkId);
        double[] aura = {1.0 / 3, 1.0 / 3, 1.0 / 3};
        String lean = ink == null || ink.type() == null ? null : DuelInkTable.DRAFT_TYPE.get(ink.type());
        if (ink != null && lean != null) {
            for (int k = 0; k < 3; k++) aura[k] = SKILL_KEYS[k].equals(lean) ? ink.typeConfidence() : (1 - ink.typeConfidence()) / 2;
        }
        double sum = stats.might() + stats.weight() + stats.speed();
        double[] grow = {1.0 / 3, 1.0 / 3, 1.0 / 3};
        if (sum > 0) {
            grow[2] = stats.might() / sum;
            grow[1] = stats.speed() / sum;
            grow[0] = stats.weight() / sum;
        }
        String best = "A";
        double bestV = -1;
        for (int k = 0; k < 3; k++) {
            double v = DuelRules.AURA * aura[k] + DuelRules.GROW * grow[k];
            if (v > bestV + 1e-12) {
                best = SKILL_KEYS[k];
                bestV = v;
            }
        }
        return best;
    }

    public static String[] stageTypes(DuelInkTable table, Profile p) {
        String ink2 = p.ink2() != null ? p.ink2() : p.ink1();
        return new String[]{typeOf(table, null, p.grown().get(0)), typeOf(table, p.ink1(), p.grown().get(1)), typeOf(table, ink2, p.grown().get(2))};
    }

    private static int sum(Skills sv) {
        return sv.A() + sv.B() + sv.C();
    }

    public static double overall(Skills sv, int stage) {
        int[] b = DuelRules.SKILL_BASE[stage];
        return (double) sum(sv) / (b[0] + b[1] + b[2]);
    }

    public static int[] evoHeartsOf(Skills[] sv) {
        int[] out = new int[2];
        for (int k = 0; k < 2; k++) {
            out[k] = Math.max(DuelRules.EVO_MIN, (int) Math.round(DuelRules.EVO_BASE[k] + DuelRules.EVO_PER_OVR[k] * (overall(sv[k + 1], k + 1) - 1)));
        }
        return out;
    }

    public static int inkMatch(DuelInkTable table, String ink1, String ink2) {
        if (ink1 == null || ink2 == null) return 0;
        if (ink1.equals(ink2)) return 2;
        DuelInkTable.InkSkill a = table.skill(ink1), b = table.skill(ink2);
        String fa = a == null ? null : a.family(), fb = b == null ? null : b.family();
        return fa != null && !fa.isEmpty() && fa.equals(fb) ? 1 : 0;
    }

    public static Stats duelistStats(DuelInkTable table, Profile p, DuelFx[] fx) {
        String ink2 = p.ink2() != null ? p.ink2() : p.ink1();
        DuelFx[] fxs = fx == null ? new DuelFx[3] : fx.clone();
        Skills[] base = skillVals(table, p.ink1(), p.ink2()), sv = new Skills[3];
        for (int st = 0; st < 3; st++) sv[st] = DuelEffects.cutSv(base[st], fxs[st]);
        DuelInkTable.InkSkill s1 = table.skill(p.ink1()), s2 = table.skill(ink2);
        return new Stats(sv, inkShares(table, p.ink1(), p.ink2()), stageTypes(table, p), p.noZero(), inkMatch(table, p.ink1(), p.ink2()), fxs,
                new String[]{null, s1 == null ? null : s1.family(), s2 == null ? null : s2.family()},
                new String[]{null, s1 == null ? null : s1.region(), s2 == null ? null : s2.region()});
    }

    private static int indexOfMax(double[] a) {
        double m = Arrays.stream(a).max().orElse(0);
        for (int k = 0; k < a.length; k++) if (a[k] == m) return k;
        return 0;
    }

    private static int indexOfMin(double[] a) {
        double m = Arrays.stream(a).min().orElse(0);
        for (int k = 0; k < a.length; k++) if (a[k] == m) return k;
        return 0;
    }
}
