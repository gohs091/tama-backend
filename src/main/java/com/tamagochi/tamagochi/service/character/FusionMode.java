package com.tamagochi.tamagochi.service.character;

import java.util.Random;

public enum FusionMode {
    SELF,
    HELD,
    FEATURE,
    MOUNT;

    public static FusionMode pick(Long seed, boolean animalLike) {
        int roll = (seed == null ? new Random() : new Random(seed)).nextInt(100);
        if (roll < 40) return SELF;
        if (animalLike) return roll < 70 ? FEATURE : MOUNT;
        if (roll < 60) return HELD;
        return roll < 80 ? FEATURE : MOUNT;
    }
}
