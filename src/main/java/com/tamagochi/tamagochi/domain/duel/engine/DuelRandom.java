package com.tamagochi.tamagochi.domain.duel.engine;

/**
 * 카드 듀얼의 운: 정수 연산만 쓰는 32비트 해시 (MurmurHash3 x86 32비트를 정수 네 개에: 판 번호 · 턴(0부터) · 쪽(0 · 1) · 자리).
 * 프론트 duelCore.ts 의 hash32 · roll · luck 과 비트까지 같다 (Math.imul · >>> 를 자바 int 연산으로 옮겼다).
 */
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

    /** 32비트 해시 (부호 없는 값을 long 으로) */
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

    /** 0 ~ n-1 (프론트: Math.floor(hash / 2^32 * n). 둘 다 정확한 값이라 같다) */
    public static int roll(int seed, int t, int a, int salt, int n) {
        return (int) ((hash32(seed, t, a, salt) * n) >>> 32);
    }

    /** 운: 천분율 920 ~ 1079 (위력에 곱하고 1000으로 나누지 않은 채 견준다) */
    public static int luck(int seed, int t, int a, int salt) {
        return 920 + roll(seed, t, a, salt, 160);
    }
}
