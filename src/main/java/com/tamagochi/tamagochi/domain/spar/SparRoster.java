package com.tamagochi.tamagochi.domain.spar;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.random.RandomGenerator;

public final class SparRoster {
    public static final int IMAGE_VERSION = 1;

    public enum Power { WEAK, NORMAL, STRONG, BOSS }

    public record Enemy(String id, String name, String faction, Power power, String axis,
                        int minLevel, int maxLevel, List<String> drops, String skill) {
        public boolean boss() {
            return power == Power.BOSS;
        }

        public String imageKey() {
            return "public/spar/" + id + ".v" + IMAGE_VERSION + ".png";
        }
    }

    private static final Map<String, Enemy> ENEMIES = load();
    private static final Map<String, List<Enemy>> DROPPERS = droppers();

    public static List<Enemy> droppersOf(String inkId) {
        return DROPPERS.getOrDefault(inkId, List.of());
    }

    public static List<String> factionsOf(String inkId) {
        return droppersOf(inkId).stream().map(Enemy::faction).distinct().toList();
    }

    private static Map<String, List<Enemy>> droppers() {
        Map<String, List<Enemy>> map = new LinkedHashMap<>();
        for (Enemy e : ENEMIES.values()) for (String ink : e.drops()) map.computeIfAbsent(ink, k -> new ArrayList<>()).add(e);
        map.replaceAll((k, list) -> list.stream()
                .sorted(java.util.Comparator.comparingInt(Enemy::minLevel).thenComparingInt(Enemy::maxLevel))
                .toList());
        return Collections.unmodifiableMap(map);
    }

    private SparRoster() {
    }

    public static Optional<Enemy> find(String id) {
        return Optional.ofNullable(id == null ? null : ENEMIES.get(id));
    }

    public static List<Enemy> all() {
        return List.copyOf(ENEMIES.values());
    }

    public static final double BOSS_CHANCE = 0.01;

    public static Enemy pick(int level, RandomGenerator random) {
        return pick(level, random, BOSS_CHANCE);
    }

    public static Enemy pick(int level, RandomGenerator random, double bossChance) {
        boolean boss = random.nextDouble() < bossChance;
        return nearest(level, random, e -> e.boss() == boss);
    }

    private static Enemy nearest(int level, RandomGenerator random, java.util.function.Predicate<Enemy> filter) {
        List<Enemy> best = new ArrayList<>();
        int bestGap = Integer.MAX_VALUE;
        for (Enemy e : ENEMIES.values()) {
            if (!filter.test(e)) continue;
            int gap = level < e.minLevel() ? e.minLevel() - level : Math.max(0, level - e.maxLevel());
            if (gap < bestGap) {
                bestGap = gap;
                best.clear();
            }
            if (gap == bestGap) best.add(e);
        }
        return best.get(random.nextInt(best.size()));
    }

    private static Map<String, Enemy> load() {
        try (InputStream in = SparRoster.class.getResourceAsStream("/spar/enemies.json")) {
            if (in == null) throw new IllegalStateException("spar/enemies.json 이 없어요");
            Map<String, Enemy> map = new LinkedHashMap<>();
            for (JsonNode n : new ObjectMapper().readTree(in)) {
                List<String> drops = new ArrayList<>();
                n.get("drops").forEach(d -> drops.add(d.asText()));
                Enemy e = new Enemy(n.get("id").asText(), n.get("name").asText(), n.get("faction").asText(),
                        Power.valueOf(n.get("power").asText().toUpperCase()), n.get("axis").asText(),
                        n.get("minLevel").asInt(), n.get("maxLevel").asInt(), List.copyOf(drops),
                        n.hasNonNull("skill") ? n.get("skill").asText() : "projectile");
                if (map.put(e.id(), e) != null) throw new IllegalStateException("중복 상대: " + e.id());
            }
            return Collections.unmodifiableMap(map);
        } catch (IOException e) {
            throw new UncheckedIOException("spar/enemies.json 을 읽지 못했어요", e);
        }
    }
}
