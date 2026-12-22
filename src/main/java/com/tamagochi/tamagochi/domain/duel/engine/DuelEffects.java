package com.tamagochi.tamagochi.domain.duel.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class DuelEffects {

    private DuelEffects() {}

    public static final Map<String, String> FX_NAMES = DuelRules.nullSafe(Map.ofEntries(
            Map.entry("fam-bane", "천적 계열"), Map.entry("fam-shield", "계열 막이"), Map.entry("body-lock", "몸 계책 막기"),
            Map.entry("region-rival", "맞수 진영"), Map.entry("type-bane", "타입 사냥"), Map.entry("stage-bane", "단계 사냥"),
            Map.entry("evo-heal", "진화 회복"), Map.entry("win-heal", "승리 회복"), Map.entry("soft-fall", "덜 잃기"), Map.entry("thorns", "가시"),
            Map.entry("bounce-back", "오뚝이"), Map.entry("regrow", "새순"), Map.entry("sticker-damp", "계책 김 빼기"),
            Map.entry("status-touch", "묻히기"), Map.entry("status-proof", "끄떡없음"), Map.entry("sticker-seal", "계책 봉인"),
            Map.entry("sticker-burn", "계책 태우기"), Map.entry("sticker-buddy", "단짝 계책"), Map.entry("sticker-boost", "계책 키우기"),
            Map.entry("pierce", "뚫기"), Map.entry("fav-skill", "좋아하는 기술"), Map.entry("type-shift", "타입 바꾸기"),
            Map.entry("counter", "받아치기"), Map.entry("first-strike", "기습"), Map.entry("last-snack", "비상 간식"),
            Map.entry("doodle-dodge", "숨 고르기"), Map.entry("coin-flip", "동전 던지기"), Map.entry("jackpot", "대박")));

    public static final Map<String, String> BODY_STK = DuelRules.nullSafe(Map.of("HUMAN", "tool", "QUAD", "dash", "DINO", "roar", "TANK", "push", "LEGLESS", "slide", "FLY", "glide"));
    public static final Map<String, String> TYPE_KEY = DuelRules.nullSafe(Map.of("def", "A", "bal", "B", "atk", "C"));
    public static final Map<String, String> BEAT_OF = DuelRules.nullSafe(Map.of("A", "B", "B", "C", "C", "A"));
    public static final Map<String, Integer> STAGE_KEY = DuelRules.nullSafe(Map.of("doodle", 0, "sketch", 1, "complete", 2));
    public static final Map<String, int[]> RATIO = DuelRules.nullSafe(Map.of("0", new int[]{0, 1}, "1/3", new int[]{1, 3}, "1/2", new int[]{1, 2}, "2/3", new int[]{2, 3}, "1/1", new int[]{1, 1}));

    public static String fxName(String t) {
        return FX_NAMES.getOrDefault(t, t);
    }

    public static double pierceOf(DuelFx f) {
        if (!DuelFx.is(f, "pierce")) return 0;
        int[] r = RATIO.get(f.ratio());
        return (double) r[0] / r[1];
    }

    public static String fxKey(DuelFx f) {
        return switch (f.t()) {
            case "stage-bane" -> f.t() + ":" + f.stage();
            case "status-touch" -> f.t() + ":" + f.status();
            case "fav-skill" -> f.t() + ":" + f.when() + ":" + f.skill();
            case "type-shift" -> f.t() + ":" + f.when() + ":" + f.type();
            default -> f.t();
        };
    }

    public static int cutOf(DuelFx f) {
        if (f == null) return 0;
        if (f.cut() != null) return f.cut();
        boolean on = DuelRules.FX_CUT_ON.containsKey(fxKey(f)) || DuelRules.FX_CUT_ON.containsKey(f.t());
        if (!on || f.tier() < 1 || f.tier() > 3) return 0;
        return DuelRules.FX_CUT[f.tier() - 1];
    }

    public static Skills cutSv(Skills sv, DuelFx f) {
        int c = cutOf(f);
        if (c == 0) return sv;
        return new Skills(cut(sv.A(), c), cut(sv.B(), c), cut(sv.C(), c));
    }

    private static int cut(int v, int c) {
        return (int) Math.round((double) (v * (100 - c)) / 100);
    }

    public static DuelFx pickEffect(List<DuelFx> cands, String grade, int r100, int r1000) {
        if (!(r100 < DuelRules.FX_ATTACH.getOrDefault(grade, 0))) return null;
        List<DuelFx> c = new ArrayList<>();
        for (DuelFx e : cands) if (e.tier() >= 1 && e.tier() <= 3) c.add(e);
        if (c.isEmpty()) return null;
        int[] tw = DuelRules.FX_WEIGHT.get(grade);
        int[] w = new int[c.size()];
        int tot = 0;
        for (int k = 0; k < c.size(); k++) {
            w[k] = tw == null ? 0 : tw[c.get(k).tier() - 1];
            tot += w[k];
        }
        if (tot == 0) {
            for (int k = 0; k < c.size(); k++) w[k] = 1;
            tot = c.size();
        }
        int x = (int) Math.floor((double) r1000 * tot / 1000), k = 0;
        while (k < c.size() - 1 && x >= w[k]) {
            x -= w[k];
            k++;
        }
        return c.get(k);
    }
}
