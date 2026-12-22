package com.tamagochi.tamagochi.domain.duel.engine;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class DuelInkTable {

    static final String SKILL_FILE = "/duel/engine/ink-skill-draft.json";
    static final String EFFECT_FILE = "/duel/engine/ink-effect-draft.json";

    public record InkSkill(String id, String grade, String family, String region, double a, double b, double c, String type, double typeConfidence) {}

    public static final Map<String, String> DRAFT_TYPE = DuelRules.nullSafe(Map.of("공격형", "B", "수비형", "A", "밸런스형", "C", "A", "A", "B", "B", "C", "C"));

    private static final class Holder {
        static final DuelInkTable TABLE = load();
    }

    public static DuelInkTable get() {
        return Holder.TABLE;
    }

    private final Map<String, InkSkill> skills;
    private final Map<String, String> effectGrades;
    private final Map<String, List<DuelFx>> effects;

    DuelInkTable(Map<String, InkSkill> skills, Map<String, String> effectGrades, Map<String, List<DuelFx>> effects) {
        this.skills = skills;
        this.effectGrades = effectGrades;
        this.effects = effects;
    }

    public InkSkill skill(String id) {
        return id == null ? null : skills.get(id);
    }

    public List<DuelFx> effectCands(String id) {
        if (id == null) return List.of();
        return effects.getOrDefault(id, List.of());
    }

    public String effectGrade(String id) {
        String g = id == null ? null : effectGrades.get(id);
        return g == null ? "COMMON" : g;
    }

    public int size() {
        return skills.size();
    }

    static DuelInkTable load() {
        ObjectMapper om = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        JsonNode skillRoot = read(om, SKILL_FILE), fxRoot = read(om, EFFECT_FILE);
        Map<String, InkSkill> skills = new HashMap<>();
        for (JsonNode n : skillRoot) {
            String id = n.path("id").asText(null);
            if (id == null) continue;
            skills.put(id, new InkSkill(id, text(n, "grade"), text(n, "family"), text(n, "region"),
                    n.path("a").asDouble(), n.path("b").asDouble(), n.path("c").asDouble(), text(n, "type"), n.path("typeConfidence").asDouble()));
        }
        Map<String, String> grades = new HashMap<>();
        Map<String, List<DuelFx>> effects = new HashMap<>();
        for (JsonNode n : fxRoot) {
            String id = n.path("id").asText(null);
            if (id == null) continue;
            if (text(n, "grade") != null) grades.put(id, text(n, "grade"));
            List<DuelFx> list = new ArrayList<>();
            for (JsonNode e : n.path("effects")) list.add(toFx(om, e));
            effects.put(id, Collections.unmodifiableList(list));
        }
        return new DuelInkTable(Collections.unmodifiableMap(skills), Collections.unmodifiableMap(grades), Collections.unmodifiableMap(effects));
    }

    static DuelFx toFx(ObjectMapper om, JsonNode e) {
        Map<String, Object> m = new HashMap<>();
        for (Map.Entry<String, JsonNode> s : e.path("slots").properties()) {
            m.put(s.getKey(), om.convertValue(s.getValue(), Object.class));
        }
        m.put("t", e.path("template").asText());
        m.put("tier", e.path("tier").asInt());
        if (e.has("cut") && !e.get("cut").isNull()) m.put("cut", e.get("cut").asInt());
        return om.convertValue(m, DuelFx.class);
    }

    private static String text(JsonNode n, String k) {
        JsonNode v = n.get(k);
        return v == null || v.isNull() ? null : v.asText();
    }

    private static JsonNode read(ObjectMapper om, String path) {
        try (InputStream in = DuelInkTable.class.getResourceAsStream(path)) {
            if (in == null) throw new IllegalStateException("잉크 초안이 없다: " + path);
            return om.readTree(in);
        } catch (IOException e) {
            throw new UncheckedIOException("잉크 초안을 읽지 못했다: " + path, e);
        }
    }
}
