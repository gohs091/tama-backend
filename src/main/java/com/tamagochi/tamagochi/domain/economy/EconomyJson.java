package com.tamagochi.tamagochi.domain.economy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Iterator;
import java.util.Set;

/** economy/*.json 을 읽는 작은 도우미. 깨진 값은 IllegalStateException (서버가 뜨지 않는다) */
final class EconomyJson {

    private EconomyJson() {}

    static JsonNode read(String resource) {
        try (InputStream in = EconomyJson.class.getResourceAsStream(resource)) {
            if (in == null) throw new IllegalStateException(resource + " 이 없어요");
            return new ObjectMapper().readTree(in);
        } catch (IOException e) {
            throw new UncheckedIOException(resource + " 을 읽지 못했어요", e);
        }
    }

    static void requireObject(JsonNode n, String where) {
        if (n == null || !n.isObject()) throw new IllegalStateException(where + " 는 객체여야 해요");
    }

    /** 밑줄(_)로 시작하는 칸은 설명이라 넘어간다. 모르는 칸이 있으면 오타로 본다 */
    static void requireKnownFields(JsonNode n, Set<String> known, String where) {
        for (Iterator<String> it = n.fieldNames(); it.hasNext(); ) {
            String f = it.next();
            if (!f.startsWith("_") && !known.contains(f)) throw new IllegalStateException(where + " 에 모르는 칸이 있어요: " + f);
        }
    }

    static JsonNode required(JsonNode n, String field, String where) {
        JsonNode v = n.get(field);
        if (v == null || v.isNull()) throw new IllegalStateException(where + "." + field + " 가 없어요");
        return v;
    }

    static int positiveInt(JsonNode n, String field, String where) {
        int v = intValue(n, field, where);
        if (v <= 0) throw new IllegalStateException(where + "." + field + " 는 0보다 커야 해요: " + v);
        return v;
    }

    static int nonNegativeInt(JsonNode n, String field, String where) {
        int v = intValue(n, field, where);
        if (v < 0) throw new IllegalStateException(where + "." + field + " 는 0 이상이어야 해요: " + v);
        return v;
    }

    private static int intValue(JsonNode n, String field, String where) {
        JsonNode v = required(n, field, where);
        if (!v.isInt()) throw new IllegalStateException(where + "." + field + " 는 정수여야 해요: " + v);
        return v.intValue();
    }

    static String text(JsonNode n, String field, String where) {
        JsonNode v = required(n, field, where);
        if (!v.isTextual() || v.asText().isBlank()) throw new IllegalStateException(where + "." + field + " 는 비어 있지 않은 글이어야 해요");
        return v.asText();
    }

    static String optionalText(JsonNode n, String field, String where) {
        JsonNode v = n.get(field);
        if (v == null || v.isNull()) return null;
        if (!v.isTextual() || v.asText().isBlank()) throw new IllegalStateException(where + "." + field + " 는 글이어야 해요");
        return v.asText();
    }

    static boolean optionalBool(JsonNode n, String field, String where) {
        JsonNode v = n.get(field);
        if (v == null || v.isNull()) return false;
        if (!v.isBoolean()) throw new IllegalStateException(where + "." + field + " 는 true/false 여야 해요");
        return v.booleanValue();
    }
}
