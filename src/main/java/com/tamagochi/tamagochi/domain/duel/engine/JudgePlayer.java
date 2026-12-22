package com.tamagochi.tamagochi.domain.duel.engine;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record JudgePlayer(
        List<String> types, List<Skills> sv, double[][] ink, int[] lp, Boolean noZero, Integer inkMatch,
        String body, String faction, String fam, List<String> deck, Integer grown, String plan, int[] evoCost,
        List<DuelFx> fx, List<String> inkFam, List<String> inkRegion) {
    public Fighter fighter() {
        Skills[] s = sv == null ? DuelistStats.flatSkills() : sv.toArray(new Skills[0]);
        int g = grown == null ? 2 : grown;
        int[] l = lp != null ? lp.clone() : DuelistStats.lostPoints(ink != null && ink.length > g && ink[g] != null ? ink[g] : new double[]{0, 0, 0});
        int[] e = evoCost != null ? evoCost.clone() : DuelistStats.evoHeartsOf(s);
        DuelFx[] f = fx == null ? null : padded(fx).toArray(new DuelFx[0]);
        return new Fighter(types.toArray(new String[0]), s, l, Boolean.TRUE.equals(noZero), inkMatch == null ? 0 : inkMatch,
                body == null ? "NONE" : body, faction == null ? "" : faction, fam == null ? "" : fam, List.copyOf(deck), g, plan, e, f,
                inkFam == null ? null : padded(inkFam).toArray(new String[0]), inkRegion == null ? null : padded(inkRegion).toArray(new String[0]), List.copyOf(deck));
    }

    private static <T> List<T> padded(List<T> v) {
        java.util.ArrayList<T> out = new java.util.ArrayList<>(v);
        while (out.size() < 3) out.add(null);
        return out;
    }
}
