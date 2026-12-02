package com.tamagochi.tamagochi.domain.duel.engine;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * 판정에 들어가는 한쪽의 값 (프론트 duelCore.ts 의 JudgePlayer 와 같은 JSON 모양). 비어 있는(null) 칸은 {@link #fighter()} 가 채운다.
 * types 낙서 · 스케치 · 완성작의 타입 · sv 모습별 기술 숫자(없으면 기본값) · ink 모습별 잉크 몫(잃는 하트의 모양) · lp 잃는 하트(없으면 잉크 몫으로)
 * noZero 예외 끄적이 · inkMatch 두 잉크의 사이 · body 몸 · faction 진영 · fam 계열(면역) · deck 스티커 다섯 장(칸 순서) · grown 키운 단계(없으면 2)
 * plan 작전(없으면 allin) · evoCost 진화 값(없으면 기술 숫자로) · fx 모습마다의 고유 효과 · inkFam · inkRegion 그 모습에 바른 잉크의 계열 · 구역
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record JudgePlayer(
        List<String> types, List<Skills> sv, double[][] ink, int[] lp, Boolean noZero, Integer inkMatch,
        String body, String faction, String fam, List<String> deck, Integer grown, String plan, int[] evoCost,
        List<DuelFx> fx, List<String> inkFam, List<String> inkRegion) {

    /** 비어 있던 값을 채운 판정용 값 (프론트 fighterOf) */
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
