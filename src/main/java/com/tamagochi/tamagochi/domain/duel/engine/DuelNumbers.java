package com.tamagochi.tamagochi.domain.duel.engine;

final class DuelNumbers {

    private DuelNumbers() {}

    static String js(double v) {
        if (v == Math.rint(v) && Math.abs(v) < 1e15) return Long.toString((long) v);
        return Double.toString(v);
    }
}
