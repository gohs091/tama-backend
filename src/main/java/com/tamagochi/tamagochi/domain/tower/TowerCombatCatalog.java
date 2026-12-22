package com.tamagochi.tamagochi.domain.tower;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamagochi.tamagochi.domain.tower.TowerMonsterCatalog.FloorMonsters;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class TowerCombatCatalog {

    private TowerCombatCatalog() {}

    static final String PLAYER_RESOURCE = "/tower/player.json";
    static final String SKILLS_RESOURCE = "/tower/skills.json";
    static final String SUPPORTS_RESOURCE = "/tower/supports.json";

    public record Melee(int damage, double cooldownSeconds, int rangePx, double arcRadians, int mpCost, int knockback) {}

    public record Ranged(int damage, double cooldownSeconds, int rangePx, int projectileSpeed,
                         double projectileLifeSeconds, int mpCost, int knockback) {}

    public record Critical(double chance, double damageMultiplier, double knockbackMultiplier) {}

    public record Block(double seconds, double extraCooldownSeconds, double damageTakenMultiplier) {}

    public record Movement(int speedPxPerSecond, double attackingSpeedMultiplier) {}

    public record Regen(int hpPerSecond, int mpPerSecond, double mpDelaySeconds) {}

    public record Hunger(int satietyBelow, double damageMultiplier, double speedMultiplier) {

        public boolean hungry(int satiety) {
            return satiety < satietyBelow;
        }
    }

    public record Defeat(String restartAt, boolean restoreHp, boolean restoreMp, boolean losesAnything) {}

    public record Player(boolean provisional, String source, String note, int hp, int mp, int mpScaleMax, String mpNote,
                         Melee melee, Ranged ranged, Critical critical, Block block, Movement movement, Regen regen,
                         Hunger hunger, Defeat defeat, String damageFormula) {
        public double outgoingDamage(double baseDamage, int satiety, double mitigation, boolean criticalHit) {
            double damage = baseDamage * mitigation;
            if (hunger.hungry(satiety)) damage *= hunger.damageMultiplier();
            if (criticalHit) damage *= critical.damageMultiplier();
            return damage;
        }

        public double incomingDamage(int monsterAttack, boolean blocking) {
            return blocking ? monsterAttack * block.damageTakenMultiplier() : monsterAttack;
        }
    }

    public record Combat(boolean provisional, Player player, List<FloorMonsters> monsters,
                         Map<String, Object> skills, Map<String, Object> supports) {}

    private static final Set<String> PLAYER_FIELDS = Set.of("provisional", "note", "source", "hp", "mp", "mpScaleMax", "mpNote",
            "melee", "ranged", "critical", "block", "movement", "regen", "hunger", "defeat", "damageFormula");
    private static final Set<String> MELEE_FIELDS = Set.of("note", "damage", "cooldownSeconds", "rangePx", "arcRadians", "mpCost", "knockback");
    private static final Set<String> RANGED_FIELDS = Set.of("note", "damage", "cooldownSeconds", "rangePx", "projectileSpeed",
            "projectileLifeSeconds", "mpCost", "knockback");
    private static final Set<String> CRITICAL_FIELDS = Set.of("note", "chance", "damageMultiplier", "knockbackMultiplier");
    private static final Set<String> BLOCK_FIELDS = Set.of("note", "seconds", "extraCooldownSeconds", "damageTakenMultiplier");
    private static final Set<String> MOVEMENT_FIELDS = Set.of("note", "speedPxPerSecond", "attackingSpeedMultiplier");
    private static final Set<String> REGEN_FIELDS = Set.of("note", "hpPerSecond", "mpPerSecond", "mpDelaySeconds");
    private static final Set<String> HUNGER_FIELDS = Set.of("note", "satietyBelow", "damageMultiplier", "speedMultiplier");
    private static final Set<String> DEFEAT_FIELDS = Set.of("note", "restartAt", "restoreHp", "restoreMp", "losesAnything");

    private static final Combat COMBAT = load();

    public static Combat combat() {
        return COMBAT;
    }

    public static Player player() {
        return COMBAT.player();
    }

    private static Combat load() {
        Player player = parsePlayer(readText(PLAYER_RESOURCE));
        List<FloorMonsters> monsters = TowerMonsterCatalog.monsters().byFloor().values().stream()
                .sorted(Comparator.comparingInt(FloorMonsters::floor)).toList();
        Map<String, Object> skills = parseDocument(readText(SKILLS_RESOURCE), "tower/skills.json", "skills");
        Map<String, Object> supports = parseDocument(readText(SUPPORTS_RESOURCE), "tower/supports.json", "supports");
        return new Combat(true, player, monsters, skills, supports);
    }

    private static String readText(String resource) {
        try (InputStream in = TowerCombatCatalog.class.getResourceAsStream(resource)) {
            if (in == null) throw new IllegalStateException(resource.substring(1) + " 이 없어요");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(resource.substring(1) + " 을 읽지 못했어요", e);
        }
    }

    private static ObjectMapper strictMapper() {
        return new ObjectMapper()
                .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }

    private static JsonNode readTree(String json, String file) {
        JsonNode root;
        try {
            root = strictMapper().readTree(json);
        } catch (IOException e) {
            throw new IllegalStateException(file + " 문법이 잘못됐어요: " + e.getMessage(), e);
        }
        if (root == null || !root.isObject()) throw new IllegalStateException(file + " 형식이 잘못됐어요");
        return root;
    }

    static Map<String, Object> parseDocument(String json, String file, String listField) {
        JsonNode root = readTree(json, file);
        JsonNode list = root.get(listField);
        if (list == null || !list.isArray() || list.isEmpty()) {
            throw new IllegalStateException(file + " 에 " + listField + " 목록이 없어요");
        }
        rejectBattlePower(root, file);
        Map<String, Object> map = strictMapper().convertValue(root, new TypeReference<LinkedHashMap<String, Object>>() {});
        return Collections.unmodifiableMap(map);
    }

    private static void rejectBattlePower(JsonNode node, String file) {
        if (node.isObject()) {
            for (Iterator<String> it = node.fieldNames(); it.hasNext(); ) {
                String name = it.next();
                String lower = name.toLowerCase(java.util.Locale.ROOT);
                if (lower.contains("battlepower") || lower.endsWith("bp")) {
                    throw new IllegalStateException(file + " 에 전투력 숫자 필드는 둘 수 없어요: " + name);
                }
            }
        }
        node.forEach(child -> rejectBattlePower(child, file));
    }

    static Player parsePlayer(String json) {
        String file = "tower/player.json";
        JsonNode root = readTree(json, file);
        requireKnownFields(root, PLAYER_FIELDS, "맨 위");
        JsonNode provisional = root.get("provisional");
        if (provisional == null || !provisional.isBoolean()) {
            throw new IllegalStateException(file + " 에 provisional(true/false)이 없어요");
        }

        JsonNode m = section(root, "melee", MELEE_FIELDS);
        Melee melee = new Melee(positiveInt(m, "damage", "melee"), positive(m, "cooldownSeconds", "melee"),
                positiveInt(m, "rangePx", "melee"), positive(m, "arcRadians", "melee"),
                nonNegativeInt(m, "mpCost", "melee"), nonNegativeInt(m, "knockback", "melee"));

        JsonNode r = section(root, "ranged", RANGED_FIELDS);
        Ranged ranged = new Ranged(positiveInt(r, "damage", "ranged"), positive(r, "cooldownSeconds", "ranged"),
                positiveInt(r, "rangePx", "ranged"), positiveInt(r, "projectileSpeed", "ranged"),
                positive(r, "projectileLifeSeconds", "ranged"),
                nonNegativeInt(r, "mpCost", "ranged"), nonNegativeInt(r, "knockback", "ranged"));

        JsonNode c = section(root, "critical", CRITICAL_FIELDS);
        Critical critical = new Critical(fraction(c, "chance", "critical"),
                atLeastOne(c, "damageMultiplier", "critical"), atLeastOne(c, "knockbackMultiplier", "critical"));

        JsonNode b = section(root, "block", BLOCK_FIELDS);
        Block block = new Block(positive(b, "seconds", "block"), nonNegative(b, "extraCooldownSeconds", "block"),
                fraction(b, "damageTakenMultiplier", "block"));

        JsonNode mv = section(root, "movement", MOVEMENT_FIELDS);
        Movement movement = new Movement(positiveInt(mv, "speedPxPerSecond", "movement"),
                fraction(mv, "attackingSpeedMultiplier", "movement"));

        JsonNode rg = section(root, "regen", REGEN_FIELDS);
        Regen regen = new Regen(nonNegativeInt(rg, "hpPerSecond", "regen"), nonNegativeInt(rg, "mpPerSecond", "regen"),
                nonNegative(rg, "mpDelaySeconds", "regen"));

        JsonNode h = section(root, "hunger", HUNGER_FIELDS);
        Hunger hunger = new Hunger(positiveInt(h, "satietyBelow", "hunger"),
                fraction(h, "damageMultiplier", "hunger"), fraction(h, "speedMultiplier", "hunger"));

        JsonNode d = section(root, "defeat", DEFEAT_FIELDS);
        Defeat defeat = new Defeat(text(d, "restartAt", "defeat"), bool(d, "restoreHp", "defeat"),
                bool(d, "restoreMp", "defeat"), bool(d, "losesAnything", "defeat"));

        return new Player(provisional.asBoolean(), text(root, "source", "맨 위"), text(root, "note", "맨 위"),
                positiveInt(root, "hp", "맨 위"), positiveInt(root, "mp", "맨 위"), positiveInt(root, "mpScaleMax", "맨 위"),
                text(root, "mpNote", "맨 위"), melee, ranged, critical, block, movement, regen, hunger, defeat,
                text(root, "damageFormula", "맨 위"));
    }

    private static JsonNode section(JsonNode root, String field, Set<String> allowed) {
        JsonNode n = root.get(field);
        if (n == null || !n.isObject()) throw new IllegalStateException("tower/player.json 에 " + field + " 가 없어요");
        requireKnownFields(n, allowed, field);
        return n;
    }

    private static int requireInt(JsonNode node, String field, String where) {
        JsonNode v = node.get(field);
        if (v == null || !v.isInt()) {
            throw new IllegalStateException("tower/player.json " + where + " 에 정수 " + field + " 가 없어요");
        }
        return v.asInt();
    }

    private static int positiveInt(JsonNode node, String field, String where) {
        int v = requireInt(node, field, where);
        if (v <= 0) throw new IllegalStateException(where + " 의 " + field + " 는 0보다 커야 해요: " + v);
        return v;
    }

    private static int nonNegativeInt(JsonNode node, String field, String where) {
        int v = requireInt(node, field, where);
        if (v < 0) throw new IllegalStateException(where + " 의 " + field + " 는 0 이상이어야 해요: " + v);
        return v;
    }

    private static double requireNumber(JsonNode node, String field, String where) {
        JsonNode v = node.get(field);
        if (v == null || !v.isNumber()) {
            throw new IllegalStateException("tower/player.json " + where + " 에 숫자 " + field + " 가 없어요");
        }
        return v.asDouble();
    }

    private static double positive(JsonNode node, String field, String where) {
        double v = requireNumber(node, field, where);
        if (!(v > 0)) throw new IllegalStateException(where + " 의 " + field + " 는 0보다 커야 해요: " + v);
        return v;
    }

    private static double nonNegative(JsonNode node, String field, String where) {
        double v = requireNumber(node, field, where);
        if (!(v >= 0)) throw new IllegalStateException(where + " 의 " + field + " 는 0 이상이어야 해요: " + v);
        return v;
    }

    private static double fraction(JsonNode node, String field, String where) {
        double v = requireNumber(node, field, where);
        if (!(v > 0 && v <= 1)) throw new IllegalStateException(where + " 의 " + field + " 는 0 초과 1 이하여야 해요: " + v);
        return v;
    }

    private static double atLeastOne(JsonNode node, String field, String where) {
        double v = requireNumber(node, field, where);
        if (!(v >= 1)) throw new IllegalStateException(where + " 의 " + field + " 는 1 이상이어야 해요: " + v);
        return v;
    }

    private static String text(JsonNode node, String field, String where) {
        JsonNode v = node.get(field);
        if (v == null || !v.isTextual() || v.asText().isBlank()) {
            throw new IllegalStateException("tower/player.json " + where + " 에 글 " + field + " 가 없어요");
        }
        return v.asText();
    }

    private static boolean bool(JsonNode node, String field, String where) {
        JsonNode v = node.get(field);
        if (v == null || !v.isBoolean()) {
            throw new IllegalStateException("tower/player.json " + where + " 에 true/false " + field + " 가 없어요");
        }
        return v.asBoolean();
    }

    private static void requireKnownFields(JsonNode node, Set<String> allowed, String where) {
        for (Iterator<String> it = node.fieldNames(); it.hasNext(); ) {
            String name = it.next();
            if (!allowed.contains(name)) {
                throw new IllegalStateException("tower/player.json " + where + " 에 모르는 필드: " + name);
            }
        }
    }
}
