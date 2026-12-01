package com.tamagochi.tamagochi.domain.duel.engine;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 끄적이 한 모습의 고유 효과 = { t: 틀, tier: 단계(1 ~ 3), …칸 } (프론트 effects.ts 의 DuelFx 와 같은 JSON 모양).
 * 칸의 이름과 값은 효과 후보 표(ink-effect-draft.json)의 slots 그대로. cut 은 그 모습의 기술 숫자를 깎는 비율(%. 없으면 틀 · 단계의 표).
 * 숫자 칸은 mult 만 소수이고 나머지는 정수다 (후보 표가 그렇다).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record DuelFx(
        String t, int tier, Integer cut,
        Integer x, Integer y, Integer n, Double mult,
        String family, String region, String body, String sticker,
        String type, String stage, String status, String when, String how,
        Integer turns, Integer low, String ratio, String skill) {

    public boolean is(String template) {
        return template.equals(t);
    }

    public static boolean is(DuelFx f, String template) {
        return f != null && template.equals(f.t);
    }

    public int xv() {
        return x == null ? 0 : x;
    }

    public int yv() {
        return y == null ? 0 : y;
    }

    public int nv() {
        return n == null ? 0 : n;
    }
}
