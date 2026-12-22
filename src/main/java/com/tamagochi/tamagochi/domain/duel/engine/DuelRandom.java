package com.tamagochi.tamagochi.domain.duel.engine;

public final class DuelRandom {

    private DuelRandom() {}

    private static int mix32(int h, int k) {
        k *= 0xCC9E2D51;
        k = Integer.rotateLeft(k, 15);
        k *= 0x1B873593;
        h ^= k;
        h = Integer.rotateLeft(h, 13);
        return h * 5 + 0xE6546B64;
    }

    public static long hash32(int seed, int t, int a, int salt) {
        int h = mix32(mix32(mix32(mix32(0x2F6B3C1D, seed), t), a), salt);
        h ^= 16;
        h ^= h >>> 16;
        h *= 0x85EBCA6B;
        h ^= h >>> 13;
        h *= 0xC2B2AE35;
        h ^= h >>> 16;
        return h & 0xFFFFFFFFL;
    }

    public static int roll(int seed, int t, int a, int salt, int n) {
        return (int) ((hash32(seed, t, a, salt) * n) >>> 32);
    }

    public static int luck(int seed, int t, int a, int salt) {
        return 920 + roll(seed, t, a, salt, 160);
    }
}
