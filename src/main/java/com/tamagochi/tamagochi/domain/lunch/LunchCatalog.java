package com.tamagochi.tamagochi.domain.lunch;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class LunchCatalog {

    private LunchCatalog() {}

    public static final int MAX_SATIETY = 100;

    public record Unlock(String type, String id) {}

    public record Lunchbox(String id, String emoji, String name, int fruitCost, int satiety) {}

    private record Data(Lunchbox lunchbox, int defaultBagSlots, int maxBagSlots, Map<String, Integer> legacySatiety) {}

    private static final Data DATA = load();

    public static Lunchbox single() {
        return DATA.lunchbox();
    }

    public static String id() {
        return DATA.lunchbox().id();
    }

    public static List<Lunchbox> all() {
        return List.of(DATA.lunchbox());
    }

    public static int defaultBagSlots() {
        return DATA.defaultBagSlots();
    }

    public static int maxBagSlots() {
        return DATA.maxBagSlots();
    }

    public static boolean isLegacy(String id) {
        return id != null && DATA.legacySatiety().containsKey(id);
    }

    public static Optional<Lunchbox> resolve(String id) {
        if (id == null || id.isBlank()) return Optional.of(single());
        String key = id.trim();
        return key.equals(id()) || isLegacy(key) ? Optional.of(single()) : Optional.empty();
    }

    public static int unitsPer(String storedId) {
        Integer old = storedId == null ? null : DATA.legacySatiety().get(storedId);
        if (old == null) return 1;
        int now = single().satiety();
        return (old + now - 1) / now;
    }

    private static Data load() {
        try (InputStream in = LunchCatalog.class.getResourceAsStream("/lunch/lunchboxes.json")) {
            if (in == null) throw new IllegalStateException("lunch/lunchboxes.json 이 없어요");
            JsonNode root = new ObjectMapper().readTree(in);

            JsonNode n = required(root, "lunchbox");
            Lunchbox box = new Lunchbox(required(n, "id").asText(), required(n, "emoji").asText(), required(n, "name").asText(),
                    required(n, "fruitCost").asInt(), required(n, "satiety").asInt());
            if (box.id().isBlank() || box.name().isBlank()) throw new IllegalStateException("이름 없는 도시락이 있어요");
            if (box.fruitCost() <= 0) throw new IllegalStateException("도시락 열매 값은 1 이상: " + box.id());
            if (box.satiety() <= 0 || box.satiety() > MAX_SATIETY) throw new IllegalStateException("도시락 포만감은 1~100: " + box.id());

            JsonNode bag = required(root, "bag");
            int defaultSlots = required(bag, "defaultSlots").asInt();
            int maxSlots = required(bag, "maxSlots").asInt();
            if (defaultSlots < 1 || maxSlots < defaultSlots) {
                throw new IllegalStateException("가방 용량은 1 이상이고 상한은 기본보다 작을 수 없어요");
            }

            Map<String, Integer> legacy = new LinkedHashMap<>();
            JsonNode l = root.get("legacySatiety");
            if (l != null && !l.isNull()) {
                for (Map.Entry<String, JsonNode> e : l.properties()) {
                    int satiety = e.getValue().asInt();
                    if (e.getKey().isBlank() || e.getKey().equals(box.id())) {
                        throw new IllegalStateException("예전 도시락 id가 잘못됐어요: " + e.getKey());
                    }
                    if (satiety <= 0) throw new IllegalStateException("예전 도시락 포만감은 1 이상: " + e.getKey());
                    legacy.put(e.getKey(), satiety);
                }
            }
            return new Data(box, defaultSlots, maxSlots, Collections.unmodifiableMap(legacy));
        } catch (IOException e) {
            throw new UncheckedIOException("lunch/lunchboxes.json 을 읽지 못했어요", e);
        }
    }

    private static JsonNode required(JsonNode parent, String field) {
        JsonNode n = parent.get(field);
        if (n == null || n.isNull()) throw new IllegalStateException("lunch/lunchboxes.json 에 " + field + " 가 없어요");
        return n;
    }
}
