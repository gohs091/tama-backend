package com.tamagochi.tamagochi.service.owndoodle;

import java.util.List;
import java.util.Map;

public final class OwnDoodleViews {

    private OwnDoodleViews() {}

    public record Look(String side, String back, String thumb, String facing) {}

    public record Item(String id, String status, String kind, String sketch, List<Look> looks, int painted, int total, boolean canRetry, String why) {}

    public record PhotoCheck(boolean ok, String reject, String kind) {}

    public record ShareCard(String url) {}

    public record Read(String kind) {}

    public record Shelf(int price, boolean open, List<Item> doodles, boolean locked) {}

    public record Egg(String sketch, String show, String drawnAt) {}

    public record Job(String publicId, Long userId, String sketchKey, String sketchData, List<String> missing, Map<String, String> have, String kind, String faction, boolean photo) {
        public Job(String publicId, Long userId, String sketchKey, String sketchData, List<String> missing, Map<String, String> have, String kind, String faction) {
            this(publicId, userId, sketchKey, sketchData, missing, have, kind, faction, false);
        }
    }
}
