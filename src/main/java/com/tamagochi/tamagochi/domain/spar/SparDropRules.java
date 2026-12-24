package com.tamagochi.tamagochi.domain.spar;

import com.tamagochi.tamagochi.domain.land.LandCatalog.Grade;

import java.util.List;
import java.util.function.ToDoubleFunction;

public final class SparDropRules {

    public static final double PER_WIN = 0.15;

    private SparDropRules() {
    }

    public static double weight(Grade grade) {
        return switch (grade) {
            case FAMILY, COMMON -> 4;
            case RARE -> 1.5;
            case LEGEND -> 0.5;
        };
    }

    public static int need(Grade grade) {
        return switch (grade) {
            case FAMILY, COMMON -> 5;
            case RARE -> 3;
            case LEGEND -> 1;
        };
    }

    public static <T> T pickWeighted(List<T> items, ToDoubleFunction<T> weight, double roll) {
        double total = items.stream().mapToDouble(weight).sum();
        if (items.isEmpty() || total <= 0) return null;
        double target = roll * total;
        for (T item : items) {
            target -= weight.applyAsDouble(item);
            if (target < 0) return item;
        }
        return items.get(items.size() - 1);
    }
}
