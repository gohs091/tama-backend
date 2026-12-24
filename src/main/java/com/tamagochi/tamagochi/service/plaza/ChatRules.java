package com.tamagochi.tamagochi.service.plaza;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class ChatRules {

    private ChatRules() {}

    public static final int MAX_CHARS = 30;
    private static final int MASK_DIGITS = 7;

    private static Lists lists;

    public static String clean(String raw) {
        if (raw == null) return null;
        String s = Normalizer.normalize(raw, Normalizer.Form.NFC).replaceAll("\\s+", " ");
        StringBuilder sb = new StringBuilder();
        s.codePoints().forEach(c -> {
            int type = Character.getType(c);
            if (Character.isISOControl(c) || type == Character.FORMAT || c == '<' || c == '>') return;
            sb.appendCodePoint(c);
        });
        s = sb.toString().strip().replaceAll("\\s+", " ");
        s = maskDigits(s);
        if (s.codePointCount(0, s.length()) > MAX_CHARS) s = s.substring(0, s.offsetByCodePoints(0, MAX_CHARS)).strip();
        return s.isEmpty() ? null : s;
    }

    private static String maskDigits(String s) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\d{" + MASK_DIGITS + ",}").matcher(s);
        StringBuilder out = new StringBuilder();
        while (m.find()) m.appendReplacement(out, "*".repeat(m.group().length()));
        m.appendTail(out);
        return out.toString();
    }

    public static boolean banned(String text) {
        if (text == null) return false;
        Lists l = lists();
        String t = squash(text);
        for (String w : l.longWords()) if (t.contains(w)) return true;
        for (String token : tokens(text)) for (String w : l.shortWords()) if (token.contains(w)) return true;
        return false;
    }

    private record Lists(List<String> longWords, List<String> shortWords) {}

    private static String squash(String text) {
        String s = Normalizer.normalize(text, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= '가' && c <= '힣') || isJamo(c) || (c >= 'a' && c <= 'z')) sb.append(c);
        }
        return sb.toString();
    }

    private static List<String> tokens(String text) {
        List<String> out = new ArrayList<>();
        StringBuilder run = new StringBuilder();
        for (String piece : text.split("\\s+")) {
            String p = squash(piece);
            if (p.isEmpty()) continue;
            if (p.length() == 1) { run.append(p); continue; }
            if (run.length() > 0) { out.add(run.toString()); run.setLength(0); }
            out.add(p);
        }
        if (run.length() > 0) out.add(run.toString());
        return out;
    }

    private static boolean isJamo(char c) {
        return c >= 'ㄱ' && c <= 'ㅎ';
    }

    private static boolean isShort(String w) {
        if (w.chars().allMatch(c -> isJamo((char) c))) return true;
        boolean hangul = w.chars().anyMatch(c -> c >= '가');
        return w.length() <= (hangul ? 2 : 3);
    }

    private static synchronized Lists lists() {
        if (lists == null) lists = load();
        return lists;
    }

    private static Lists load() {
        try (InputStream in = ChatRules.class.getResourceAsStream("/plaza/banned-words.txt")) {
            if (in == null) throw new IllegalStateException("plaza/banned-words.txt 가 없어요");
            try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                List<String> all = r.lines().map(String::strip).filter(l -> !l.isEmpty() && !l.startsWith("#"))
                        .map(ChatRules::squash).filter(l -> !l.isEmpty()).distinct().toList();
                return new Lists(all.stream().filter(w -> !isShort(w)).toList(), all.stream().filter(ChatRules::isShort).toList());
            }
        } catch (IOException e) {
            throw new UncheckedIOException("plaza/banned-words.txt 를 읽지 못했어요", e);
        }
    }
}
