package com.tamagochi.tamagochi.domain.economy;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.tamagochi.tamagochi.domain.economy.EconomyJson.*;

public record MasteryRules(List<Integer> costs, List<String> skills) {

    static final String RESOURCE = "/economy/mastery.json";

    public static MasteryRules load() {
        return parse(read(RESOURCE));
    }

    static MasteryRules parse(JsonNode root) {
        String file = "economy/mastery.json";
        requireObject(root, file);
        requireKnownFields(root, Set.of("costs", "skills"), file);
        List<Integer> costs = new ArrayList<>();
        for (JsonNode n : list(root, "costs", file)) {
            if (!n.isInt() || n.intValue() <= 0) throw new IllegalStateException(file + ".costs 는 0보다 큰 정수여야 해요: " + n);
            costs.add(n.intValue());
        }
        List<String> skills = new ArrayList<>();
        for (JsonNode n : list(root, "skills", file)) {
            if (!n.isTextual() || !n.asText().matches("[a-z]{1,20}")) throw new IllegalStateException(file + ".skills 는 영어 소문자 이름이어야 해요: " + n);
            skills.add(n.asText());
        }
        if (new HashSet<>(skills).size() != skills.size()) throw new IllegalStateException(file + ".skills 에 같은 이름이 있어요");
        return new MasteryRules(List.copyOf(costs), List.copyOf(skills));
    }

    private static JsonNode list(JsonNode root, String field, String file) {
        JsonNode list = required(root, field, file);
        if (!list.isArray() || list.isEmpty()) throw new IllegalStateException(file + "." + field + " 는 비어 있지 않은 배열이어야 해요");
        return list;
    }

    public boolean knows(String skill) {
        return skill != null && skills.contains(skill);
    }

    public int max() {
        return costs.size();
    }

    public int cost(int level) {
        return costs.get(level - 1);
    }

    public Map<String, Integer> levels(Map<String, Integer> saved) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (String skill : skills) out.put(skill, Math.min(max(), saved.getOrDefault(skill, 0)));
        return out;
    }
}
