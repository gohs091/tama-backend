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

/**
 * 잉크 초안 두 장 (프론트 src/duel/dev 의 inkSkillDraft.json · inkEffectDraft.json 을 그대로 복사한 것. 바뀌면 통째로 다시 복사한다):
 * resources/duel/engine/ink-skill-draft.json 잉크 성향 (등급 · a/b/c 몫 · 기운 · 계열 · 구역)
 * resources/duel/engine/ink-effect-draft.json 잉크마다의 고유 효과 후보
 * 코드는 내용(어떤 잉크가 있는지)에 기대지 않는다: 없는 잉크는 성향이 없고(고른 성향) 효과 후보도 없다.
 */
public final class DuelInkTable {

    static final String SKILL_FILE = "/duel/engine/ink-skill-draft.json";
    static final String EFFECT_FILE = "/duel/engine/ink-effect-draft.json";

    /** 잉크 성향 한 줄. type 은 AI가 본 기운 (초안의 예전 이름: DRAFT_TYPE 으로 글자로 바꿔 읽는다) */
    public record InkSkill(String id, String grade, String family, String region, double a, double b, double c, String type, double typeConfidence) {}

    /** 초안의 type 값 → 타입 글자 (초안의 "공격형" = B · "밸런스형" = C · "수비형" = A) */
    public static final Map<String, String> DRAFT_TYPE = DuelRules.nullSafe(Map.of("공격형", "B", "수비형", "A", "밸런스형", "C", "A", "A", "B", "B", "C", "C"));

    private static final class Holder {
        static final DuelInkTable TABLE = load();
    }

    /** 운영에서 쓰는 표 (처음 부를 때 한 번 읽는다) */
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

    /** 잉크 성향 (없으면 null) */
    public InkSkill skill(String id) {
        return id == null ? null : skills.get(id);
    }

    /** 그 잉크의 효과 후보 (없으면 빈 목록. 단계 4 · 잠긴 후보도 그대로: pickEffect 가 건너뛴다) */
    public List<DuelFx> effectCands(String id) {
        if (id == null) return List.of();
        return effects.getOrDefault(id, List.of());
    }

    /** 효과 표의 잉크 등급 (없으면 흔한) */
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

    /** 후보 한 줄을 판정의 효과로: { …칸, t: 틀, tier, cut(있으면) } (프론트 effectDraft.ts 의 toFx) */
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
