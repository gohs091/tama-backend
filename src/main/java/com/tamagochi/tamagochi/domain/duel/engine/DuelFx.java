package com.tamagochi.tamagochi.domain.duel.engine;

import com.fasterxml.jackson.annotation.JsonInclude;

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
