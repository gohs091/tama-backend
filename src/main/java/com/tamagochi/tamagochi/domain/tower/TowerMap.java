package com.tamagochi.tamagochi.domain.tower;

import java.util.List;

public record TowerMap(int floor, int map, String faction, long seed, int width, int height, int tileSize,
                       List<List<Integer>> tiles, List<List<Integer>> collision, Point entry, Point exit,
                       List<Spawn> spawns, Arena bossArena, List<Rescue> rescues, Theme theme, boolean provisional) {

    public static final String ROLE_NORMAL = "normal";
    public static final String ROLE_SWARM = "swarm";
    public static final String ROLE_BOSS = "boss";

    public enum Tile {
        FLOOR(true),
        FLOOR_ALT(true),
        WALL(false),
        OBSTACLE(false),
        HAZARD(false),
        ENTRY(true),
        EXIT(true),
        ARENA(true),
        RESCUE(true);

        private final boolean walkable;

        Tile(boolean walkable) {
            this.walkable = walkable;
        }

        public int id() {
            return ordinal();
        }

        public boolean walkable() {
            return walkable;
        }

        public String key() {
            return name().toLowerCase();
        }
    }

    public record Point(int x, int y) {}

    public record Spawn(int x, int y, String role) {}

    public record Rescue(int x, int y, String npcId) {}

    public record Arena(int x, int y, int width, int height, Point center) {

        public boolean contains(int px, int py) {
            return px >= x && px < x + width && py >= y && py < y + height;
        }
    }

    public record TileType(int id, String key, String name, boolean walkable, String color) {}

    public record Theme(String id, String name, String background, List<TileType> tileTypes) {}
}
