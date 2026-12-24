package com.tamagochi.tamagochi.domain.point;

import java.util.Arrays;
import java.util.Optional;

public enum InkExchange {
    INK_1500("ink.1500", 10, 1500),
    INK_4500("ink.4500", 30, 4500),
    INK_8000("ink.8000", 50, 8000);

    private final String id;
    private final int redCost;
    private final int points;

    InkExchange(String id, int redCost, int points) {
        this.id = id;
        this.redCost = redCost;
        this.points = points;
    }

    public String getId() {
        return id;
    }

    public int getRedCost() {
        return redCost;
    }

    public int getPoints() {
        return points;
    }

    public static Optional<InkExchange> findById(String id) {
        return Arrays.stream(values()).filter(p -> p.id.equals(id)).findFirst();
    }
}
