package com.tamagochi.tamagochi.domain.duel.engine;

import java.util.Arrays;
import java.util.List;

/**
 * 끄적이마다 따로 정해지는 듀얼 숫자 (프론트 skillRules.ts 를 그대로 옮긴 것): 모습별 기술 숫자 · 잉크 몫 · 타입 · 잃는 하트 · 진화 값 · 두 잉크의 사이.
 * 소수 셈은 프론트와 같은 순서로 한다 (반올림은 Math.round: 둘 다 +∞ 쪽으로 반올림).
 */
public final class DuelistStats {

    private DuelistStats() {}

    public static final String[] SKILL_KEYS = {"A", "B", "C"};

    /** 키운 방향: 그 모습으로 진화하는 순간의 세 스탯. 위력 → 공격형(C) · 날쌤 → 밸런스형(B) · 무게 → 수비형(A) */
    public record GrowStats(double might, double weight, double speed) {
        public static final GrowStats ZERO = new GrowStats(0, 0, 0);
    }

    /** 끄적이 한 마리: 계보(스케치 · 완성작으로 진화할 때 바른 잉크 id)와 모습마다 진화하는 순간의 스탯 */
    public record Profile(List<String> lineage, List<GrowStats> grown, boolean noZero) {
        public String ink1() {
            return lineage.get(0);
        }

        public String ink2() {
            return lineage.get(1);
        }
    }

    /** 판정 값 가운데 계보 · 스탯 · 효과로 정해지는 것 */
    public record Stats(Skills[] sv, double[][] ink, String[] types, boolean noZero, int inkMatch, DuelFx[] fx, String[] inkFam, String[] inkRegion) {}

    /** 모습별로 잉크가 더한 몫 [낙서(없음), 스케치(잉크1), 완성작(잉크1 + 잉크2)]. 없는 잉크는 보통 등급 · 고른 성향 */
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

    /** 모습별 기술 숫자 = 기본 숫자 + 잉크 몫 (같은 잉크 두 번이면 완성작의 몫이 가장 큰 기술 +15 · 가장 작은 기술 −10) */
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

    /** 아무 잉크도 없을 때: 모든 모습이 기본 숫자 그대로 */
    public static Skills[] flatSkills() {
        Skills[] out = new Skills[3];
        for (int st = 0; st < 3; st++) out[st] = new Skills(DuelRules.SKILL_BASE[st][0], DuelRules.SKILL_BASE[st][1], DuelRules.SKILL_BASE[st][2]);
        return out;
    }

    /** 잉크 몫이 어느 쪽으로 기울었나 (A · B · C · even) */
    public static String skillLean(double[] ink) {
        double t = ink[0] + ink[1] + ink[2];
        if (!(t > 0)) return "even";
        double[] s = {ink[0] / t, ink[1] / t, ink[2] / t};
        int k = indexOfMax(s);
        return s[k] > DuelRules.LEAN ? SKILL_KEYS[k] : "even";
    }

    /** 잃는 하트 [낙서에게, 스케치에게, 완성작에게 졌을 때]: 키운 단계의 잉크 몫 비율로 */
    public static int[] lostPoints(double[] ink) {
        return DuelRules.LOST_POINTS.get(skillLean(ink)).clone();
    }

    /** 타입 = aura × 기운 + grow × 키운 방향 중 가장 큰 것 (같으면 A · B · C 순서로 먼저 것) */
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
            grow[2] = stats.might() / sum;  // 위력 → C
            grow[1] = stats.speed() / sum;  // 날쌤 → B
            grow[0] = stats.weight() / sum; // 무게 → A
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

    /** 모습별 타입 [낙서, 스케치, 완성작]: 그 모습으로 진화하는 순간의 마지막 잉크와 스탯으로 */
    public static String[] stageTypes(DuelInkTable table, Profile p) {
        String ink2 = p.ink2() != null ? p.ink2() : p.ink1();
        return new String[]{typeOf(table, null, p.grown().get(0)), typeOf(table, p.ink1(), p.grown().get(1)), typeOf(table, ink2, p.grown().get(2))};
    }

    private static int sum(Skills sv) {
        return sv.A() + sv.B() + sv.C();
    }

    /** 오버롤 배수: 그 모습의 기술 숫자 합 ÷ 그 단계 기본 숫자의 합 */
    public static double overall(Skills sv, int stage) {
        int[] b = DuelRules.SKILL_BASE[stage];
        return (double) sum(sv) / (b[0] + b[1] + b[2]);
    }

    /** 진화 값(메모리) [스케치로, 완성작으로]: 그 모습의 오버롤 배수로. 반올림, 최소 1 */
    public static int[] evoHeartsOf(Skills[] sv) {
        int[] out = new int[2];
        for (int k = 0; k < 2; k++) {
            out[k] = Math.max(DuelRules.EVO_MIN, (int) Math.round(DuelRules.EVO_BASE[k] + DuelRules.EVO_PER_OVR[k] * (overall(sv[k + 1], k + 1) - 1)));
        }
        return out;
    }

    /** 두 잉크의 사이 (같은 색 덧칠이 본다): 2 같은 잉크 두 번 · 1 같은 계열 · 0 다르거나 잉크가 하나뿐 */
    public static int inkMatch(DuelInkTable table, String ink1, String ink2) {
        if (ink1 == null || ink2 == null) return 0;
        if (ink1.equals(ink2)) return 2;
        DuelInkTable.InkSkill a = table.skill(ink1), b = table.skill(ink2);
        String fa = a == null ? null : a.family(), fb = b == null ? null : b.family();
        return fa != null && !fa.isEmpty() && fa.equals(fb) ? 1 : 0;
    }

    /**
     * 끄적이 한 마리를 판정 값으로 (프론트 duelistStats). fx 를 주면 효과가 붙은 모습의 기술 숫자를 깎는다.
     * 잃는 하트 · 진화 값은 판정이 잉크 몫 · 기술 숫자로 정한다 ({@link JudgePlayer#fighter()}).
     */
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
