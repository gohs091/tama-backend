package com.tamagochi.tamagochi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 사용자 글에 옛 이름 "딱지" · "스티커" · "듀얼"이 남지 않았는지 (2026-12-01 주인 결정: 딱지 · 스티커 → 계책, 12-02: 듀얼 → 겨루기. 프론트 noOldWords.test.ts 와 같은 일).
 * <p>
 * 본다: src/main/java 의 문자열 글(예외 메시지 · 응답 글 · 효과 문장 · 판정 기록), src/main/resources 의 .json 값.
 * 빼는 것: 주석 · 코드 이름(문자열 밖) · 로그 글(log.xxx( 로 시작하는 문장) · JSON 의 "_" 로 시작하는 설명 칸 · 등딱지(거북 등껍질).
 */
class NoOldWordsTest {

    private static final Pattern OLD = Pattern.compile("딱지|스티커|듀얼");
    private static final Pattern ALLOW = Pattern.compile("등딱지");
    private static final Pattern LOG_CALL = Pattern.compile("\\blog\\s*\\.\\s*(trace|debug|info|warn|error)\\s*\\(");

    static boolean bad(String text) {
        return OLD.matcher(ALLOW.matcher(text).replaceAll("")).find();
    }

    @Test
    @DisplayName("자바 문자열 글(로그 · 주석 빼고)에 딱지 · 스티커 · 듀얼 0건")
    void javaStrings() throws IOException {
        List<String> hits = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            files.filter(p -> p.toString().endsWith(".java")).forEach(p -> hits.addAll(javaHits(p)));
        }
        assertThat(hits).isEmpty();
    }

    @Test
    @DisplayName("자료 파일(.json) 값(\"_\" 설명 칸 빼고)에 딱지 · 스티커 · 듀얼 0건")
    void jsonValues() throws IOException {
        ObjectMapper om = new ObjectMapper();
        List<String> hits = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/resources"))) {
            for (Path p : files.filter(p -> p.toString().endsWith(".json")).toList()) {
                walk(om.readTree(p.toFile()), "", p.toString().replace('\\', '/'), hits);
            }
        }
        assertThat(hits).isEmpty();
    }

    @Test
    @DisplayName("찾는 장치가 실제로 찾는다 (주석 · 로그 · 등딱지는 뺀다)")
    void finderWorks() {
        assertThat(bad("딱지 대회")).isTrue();
        assertThat(bad("없는 스티커예요.")).isTrue();
        assertThat(bad("등딱지에 쏙 들어간다")).isFalse();
        assertThat(bad("계책 대회")).isFalse();
        assertThat(bad("듀얼 판을 찾을 수 없어요.")).isTrue();
        assertThat(bad("겨루기가 시작되면")).isFalse();

        String src = """
                class A {
                    // 스티커 주석
                    /* 딱지 주석 */
                    void f() {
                        log.info("스티커 로그 - user: {}", 1);
                        log.warn("여러 줄 " +
                                "스티커 로그");
                        String ok = "계책"; char c = '"';
                        throw new CodedException("UNKNOWN_STICKER", "없는 스티커예요.");
                    }
                }
                """;
        assertThat(literalHits(src, "A.java")).containsExactly("A.java:9 없는 스티커예요.");
    }

    private static void walk(JsonNode n, String key, String where, List<String> out) {
        if (n.isTextual()) {
            if (!key.startsWith("_") && bad(n.asText())) out.add(where + " \"" + key + "\": " + n.asText());
        } else if (n.isArray()) {
            for (JsonNode x : n) walk(x, key, where, out);
        } else if (n.isObject()) {
            for (Map.Entry<String, JsonNode> e : n.properties()) walk(e.getValue(), e.getKey(), where, out);
        }
    }

    private static List<String> javaHits(Path p) {
        try {
            String src = Files.readString(p, StandardCharsets.UTF_8);
            return OLD.matcher(src).find() ? literalHits(src, p.toString().replace('\\', '/')) : List.of();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * 주석을 건너뛰며 문자열 · 글 덩이(""") 를 찾아, 옛 이름이 든 것 가운데 로그 문장 안이 아닌 것을 "파일:줄 글" 로.
     * 로그 문장인지는 그 문자열 앞의 문장 머리(마지막 ; { } 다음부터)에 log.xxx( 가 있는지로 본다.
     */
    static List<String> literalHits(String src, String where) {
        List<String> out = new ArrayList<>();
        StringBuilder code = new StringBuilder();   // 주석 · 문자열을 뺀 코드 (문장 머리를 찾는 데 쓴다)
        int i = 0, n = src.length();
        while (i < n) {
            char c = src.charAt(i);
            if (c == '/' && i + 1 < n && src.charAt(i + 1) == '/') {
                while (i < n && src.charAt(i) != '\n') i++;
            } else if (c == '/' && i + 1 < n && src.charAt(i + 1) == '*') {
                int end = src.indexOf("*/", i + 2);
                i = end < 0 ? n : end + 2;
            } else if (c == '\'') {
                i++;
                while (i < n && src.charAt(i) != '\'') i += src.charAt(i) == '\\' ? 2 : 1;
                i++;
                code.append("'x'");
            } else if (c == '"') {
                int start = i;
                String text;
                if (src.startsWith("\"\"\"", i)) {
                    int end = src.indexOf("\"\"\"", i + 3);
                    end = end < 0 ? n : end;
                    text = src.substring(i + 3, end);
                    i = end + 3;
                } else {
                    i++;
                    StringBuilder sb = new StringBuilder();
                    while (i < n && src.charAt(i) != '"' && src.charAt(i) != '\n') {
                        if (src.charAt(i) == '\\' && i + 1 < n) { sb.append(src, i, i + 2); i += 2; } else sb.append(src.charAt(i++));
                    }
                    i++;
                    text = sb.toString();
                }
                if (bad(text) && !LOG_CALL.matcher(statementHead(code)).find()) {
                    int line = (int) src.substring(0, start).chars().filter(ch -> ch == '\n').count() + 1;
                    out.add(where + ":" + line + " " + text.strip());
                }
                code.append("\"\"");
            } else {
                code.append(c);
                i++;
            }
        }
        return out;
    }

    private static String statementHead(CharSequence code) {
        int k = code.length() - 1;
        while (k >= 0 && ";{}".indexOf(code.charAt(k)) < 0) k--;
        return code.subSequence(k + 1, code.length()).toString();
    }
}
