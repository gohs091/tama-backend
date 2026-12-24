package com.tamagochi.tamagochi.domain.farm;

import java.time.Duration;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class FarmCatalog {

    private FarmCatalog() {}

    public record Crop(String id, Duration grow, int fruit, int seedCost) {}

    public static final Map<String, Crop> CROPS;
    static {
        Map<String, Crop> m = new LinkedHashMap<>();
        m.put("strawberry", new Crop("strawberry", Duration.ofMinutes(30), 1, 5));
        m.put("blueberry", new Crop("blueberry", Duration.ofHours(4), 3, 10));
        m.put("pumpkin", new Crop("pumpkin", Duration.ofHours(12), 8, 20));
        CROPS = java.util.Collections.unmodifiableMap(m);
    }

    public static final int PLOTS = 9;
    public static final Set<Integer> INITIAL_OPEN = Set.of(0, 1, 3, 4);
    public static final List<Integer> UNLOCK_PRICES = List.of(15, 30, 50, 80, 120);

    public static final int WATER_SPEED = 2;
    public static final Duration WATER_MAX = Duration.ofHours(8);

    public static final Duration AD_WATER = Duration.ofHours(2);
    public static final int AD_PER_DAY = 2;

    public enum Quest {
        MEAT(3, Duration.ofMinutes(20), 0, false),
        PILL(3, Duration.ofMinutes(20), 0, false),
        TRAIN(3, Duration.ofMinutes(20), 0, false),
        BATTLE(1, Duration.ofHours(1), 5, true);

        public final int need;
        public final Duration water;
        public final int fruit;
        public final boolean side;

        Quest(int need, Duration water, int fruit, boolean side) {
            this.need = need;
            this.water = water;
            this.fruit = fruit;
            this.side = side;
        }
    }

    public static final List<Quest> DAILY = List.of(Quest.MEAT, Quest.PILL, Quest.TRAIN);
    private static final List<Quest> SIDES = List.of(Quest.BATTLE);

    public static Optional<Quest> sideQuest(LocalDate day) {
        long d = day.toEpochDay();
        if (d % 2 != 0) return Optional.empty();
        return Optional.of(SIDES.get((int) ((d / 2) % SIDES.size())));
    }

    public static Crop crop(String id) {
        Crop c = id == null ? null : CROPS.get(id);
        if (c == null) throw new IllegalArgumentException("없는 작물이에요.");
        return c;
    }

    public static void requirePlot(int plot) {
        if (plot < 0 || plot >= PLOTS) throw new IllegalArgumentException("없는 밭이에요.");
    }
}
