package com.tamagochi.tamagochi.domain.economy;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static com.tamagochi.tamagochi.domain.economy.EconomyJson.*;

/**
 * 출석 도장판 (resources/economy/attendance.json). 서버가 뜰 때 읽고(AttendanceService), 잘못된 파일이면 뜨지 않는다.
 * 숫자는 파일에만 있다. 바꿀 때는 JSON 만 고치고 version 을 올린다.
 */
public final class AttendanceCatalog {

    private AttendanceCatalog() {}

    static final String RESOURCE = "/economy/attendance.json";

    /** 칸 하나. slot 은 1부터. extra 는 나중의 봉지 쿠폰 자리 (지금은 늘 null) */
    public record Slot(int slot, int ink, boolean big, JsonNode extra) {}

    /** 이어서 올 때의 덤: min(max, perDay × (streak − 1)) */
    public record StreakBonus(int perDay, int max) {
        public int bonus(int streak) {
            return Math.min(max, perDay * Math.max(0, streak - 1));
        }
    }

    public record Card(int version, List<Slot> slots, StreakBonus streakBonus) {
        public int size() {
            return slots.size();
        }

        /** slot(1부터)의 칸 */
        public Slot slot(int slot) {
            return slots.get(slot - 1);
        }
    }

    private static final Card CARD = parse(read(RESOURCE));

    public static Card card() {
        return CARD;
    }

    /** 파일을 읽는 것과 테스트가 같이 쓴다 */
    static Card parse(JsonNode root) {
        String file = "economy/attendance.json";
        requireObject(root, file);
        requireKnownFields(root, Set.of("version", "slots", "streakBonus"), file);
        int version = positiveInt(root, "version", file);

        JsonNode list = required(root, "slots", file);
        if (!list.isArray() || list.isEmpty()) throw new IllegalStateException(file + " 의 slots 는 비어 있지 않은 배열이어야 해요");
        List<Slot> slots = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            String where = "slots[" + i + "]";
            JsonNode n = list.get(i);
            requireObject(n, where);
            requireKnownFields(n, Set.of("ink", "big", "extra"), where);
            JsonNode extra = n.get("extra");
            slots.add(new Slot(i + 1, positiveInt(n, "ink", where), optionalBool(n, "big", where),
                    extra == null || extra.isNull() ? null : extra));
        }

        JsonNode b = required(root, "streakBonus", file);
        requireObject(b, "streakBonus");
        requireKnownFields(b, Set.of("perDay", "max"), "streakBonus");
        StreakBonus bonus = new StreakBonus(nonNegativeInt(b, "perDay", "streakBonus"), nonNegativeInt(b, "max", "streakBonus"));
        return new Card(version, List.copyOf(slots), bonus);
    }
}
