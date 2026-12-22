package com.tamagochi.tamagochi.service.plaza;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamagochi.tamagochi.domain.spar.SparRoster;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

public final class PlazaMobs {
    public record Spawn(int x, int y, String enemy) {}

    public record Kind(int hp, int minLevel, int maxLevel) {}

    static final double WORLD_W = 72, WORLD_H = 30.4;
    static final double NEAR = 5;

    private PlazaMobs() {}

    public static List<Spawn> load() {
        try (InputStream in = PlazaMobs.class.getResourceAsStream("/plaza/mobs.json")) {
            if (in == null) throw new IllegalStateException("plaza/mobs.json 이 없어요");
            List<Spawn> list = new ArrayList<>();
            for (JsonNode n : new ObjectMapper().readTree(in)) {
                Spawn s = new Spawn(n.get("x").asInt(), n.get("y").asInt(), n.get("e").asText());
                kind(s.enemy());
                list.add(s);
            }
            return List.copyOf(list);
        } catch (IOException e) {
            throw new UncheckedIOException("plaza/mobs.json 을 읽지 못했어요", e);
        }
    }

    public static Kind kind(String enemy) {
        SparRoster.Enemy e = SparRoster.find(enemy).orElseThrow(() -> new IllegalStateException("스파링 명단에 없는 상대: " + enemy));
        int hp = switch (e.power()) {
            case WEAK -> 3;
            case NORMAL -> 5;
            case STRONG, BOSS -> 7;
        };
        return new Kind(hp, e.minLevel(), e.maxLevel());
    }

    public static int damage(int level, Kind k) {
        if (level >= k.maxLevel() + 10) return k.hp();
        if (level > k.maxLevel()) return 3;
        if (level >= k.minLevel()) return 2;
        return 1;
    }

    public static boolean near(int mx, int my, Spawn s) {
        double dx = (mx - s.x()) * WORLD_W / 1000, dy = (my - s.y()) * WORLD_H / 1000;
        return Math.sqrt(dx * dx + dy * dy) <= NEAR;
    }
}
