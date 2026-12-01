package com.tamagochi.tamagochi.service.duel;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.Map;

/** 기대값 JSON 을 비교할 때 숫자를 값으로만 본다 (8 과 8.0 은 같다) */
final class DuelReferenceNorm {

    private DuelReferenceNorm() {}

    static JsonNode norm(JsonNode n) {
        if (n == null) return null;
        if (n.isNumber()) {
            double d = n.asDouble();
            return d == Math.rint(d) ? JsonNodeFactory.instance.numberNode(n.asLong()) : JsonNodeFactory.instance.numberNode(d);
        }
        if (n.isArray()) {
            ArrayNode a = JsonNodeFactory.instance.arrayNode();
            for (JsonNode x : n) a.add(norm(x));
            return a;
        }
        if (n.isObject()) {
            ObjectNode o = JsonNodeFactory.instance.objectNode();
            for (Map.Entry<String, JsonNode> e : n.properties()) o.set(e.getKey(), norm(e.getValue()));
            return o;
        }
        return n;
    }
}
