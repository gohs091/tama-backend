package com.tamagochi.tamagochi.domain.duel.engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 판정 모듈의 작은 조각들: 운 · 효과 고르기 · 효과 문장 · 스티커 값 (기대값은 프론트 코드를 같은 입력으로 돌린 값) */
class DuelEngineUnitTest {

    static final ObjectMapper OM = new ObjectMapper();

    @Test
    void 운은_프론트와_비트까지_같다() {
        // [판 번호, 턴, 쪽, 자리, hash32, roll(…, 3), luck] — 프론트 duelCore.ts 로 낸 값
        long[][] want = {
                {0, 0, 0, 0, 4015079410L, 2, 1069},
                {1, 2, 3, 4, 2147166293L, 1, 999},
                {407, 5, 1, 31, 857542226L, 0, 951},
                {-7, 0, 1, 91, 1237484647L, 0, 966},
                {999999999, 59, 0, 50, 1452384776L, 1, 974},
                {2147483647, 1, 1, 77, 901417526L, 0, 953},
        };
        for (long[] w : want) {
            int s = (int) w[0], t = (int) w[1], a = (int) w[2], salt = (int) w[3];
            assertThat(DuelRandom.hash32(s, t, a, salt)).isEqualTo(w[4]);
            assertThat(DuelRandom.roll(s, t, a, salt, 3)).isEqualTo((int) w[5]);
            assertThat(DuelRandom.luck(s, t, a, salt)).isEqualTo((int) w[6]);
        }
        for (int s = 0; s < 300; s++) assertThat(DuelRandom.luck(s, s % 7, s % 2, 0)).isBetween(920, 1079);
    }

    @Test
    void 효과_고르기는_프론트와_같다() {
        DuelInkTable table = DuelInkTable.get();
        Object[][] want = {
                {"rabbit", 0, 0, "first-strike"}, {"rabbit", 29, 500, "first-strike"}, {"rabbit", 50, 999, null},
                {"red-dragon", 0, 0, "sticker-burn"}, {"red-dragon", 10, 900, "fam-bane"}, {"red-dragon", 84, 300, "sticker-burn"},
                {"hedgehog", 0, 0, "thorns"}, {"hedgehog", 10, 900, "fav-skill"}, {"hedgehog", 84, 300, null},
                {"sea-turtle", 29, 500, "soft-fall"}, {"sea-turtle", 50, 999, null},
        };
        for (Object[] w : want) {
            String ink = (String) w[0];
            DuelFx f = DuelEffects.pickEffect(table.effectCands(ink), table.effectGrade(ink), (int) w[1], (int) w[2]);
            assertThat(f == null ? null : f.t()).as(ink + " " + w[1] + " " + w[2]).isEqualTo(w[3]);
        }
        DuelFx dragon = DuelEffects.pickEffect(table.effectCands("red-dragon"), "LEGEND", 10, 900);
        assertThat(dragon.family()).isEqualTo("heraldry");
        assertThat(dragon.x()).isEqualTo(12);
        assertThat(dragon.tier()).isEqualTo(2);
        assertThat(dragon.cut()).isEqualTo(0);
        // 없는 잉크는 후보가 없다
        assertThat(table.effectCands("no-such-ink")).isEmpty();
        assertThat(DuelEffects.pickEffect(table.effectCands("no-such-ink"), "LEGEND", 0, 0)).isNull();
    }

    @Test
    void 효과_문장은_후보_표의_text_와_같다() throws IOException {
        JsonNode draft;
        try (InputStream in = DuelInkTable.class.getResourceAsStream(DuelInkTable.EFFECT_FILE)) {
            draft = OM.readTree(in);
        }
        int n = 0;
        for (JsonNode ink : draft) {
            for (JsonNode e : ink.path("effects")) {
                if (e.path("locked").asBoolean(false)) continue;
                DuelFx f = DuelInkTable.toFx(OM, e);
                assertThat(DuelEffectText.text(f)).as(ink.get("id").asText() + " " + f.t()).isEqualTo(e.get("text").asText());
                n++;
            }
        }
        assertThat(n).isGreaterThan(500);
        assertThat(DuelEffectText.text(new DuelFx("status-touch", 1, null, null, null, null, null, null, null, null, null, null, null, "poison", "win", null, 1, null, null, null)))
                .isEqualTo("이긴 턴에 상대에게 독을 묻혀요 (한 턴 동안)");
        assertThat(DuelEffectText.text(new DuelFx("type-shift", 1, null, null, null, null, null, null, null, null, null, "def", null, null, "low", null, null, 15, null, null)))
                .isEqualTo("하트가 15 아래면 수비형으로 바뀌어요");
    }

    @Test
    void 턴_플레이어는_지난_턴에_이긴_쪽() {
        int first = DuelCore.leadOf(0, 3, -1, -1);
        assertThat(first).isEqualTo(DuelRandom.roll(3, 0, 0, DuelRules.LEAD_SALT, 2));
        assertThat(DuelCore.leadOf(1, 3, 0, first)).isEqualTo(1); // 0쪽이 졌다 → 1쪽이 이겼다
        assertThat(DuelCore.leadOf(1, 3, 1, first)).isEqualTo(0);
        assertThat(DuelCore.leadOf(2, 3, -1, 0)).isEqualTo(1);    // 아무도 잃지 않은 턴 뒤는 번갈아
        assertThat(DuelCore.leadOf(2, 3, -1, 1)).isEqualTo(0);
    }

    @Test
    void 진영_할인은_값_10_이상인_스티커에만() {
        assertThat(DuelCore.cardCost("giant", "jt")).isEqualTo(15);
        assertThat(DuelCore.cardCost("giant", "ns")).isEqualTo(20);
        assertThat(DuelCore.cardCost("summon", "ns")).isEqualTo(10);
        assertThat(DuelCore.cardCost("border", "ns")).isEqualTo(5);
        assertThat(DuelCore.cardCost("stC", "ds")).isEqualTo(5);
        assertThat(DuelCore.cardCost("rust", "me")).isEqualTo(0);
    }

    @Test
    void 잉크_초안을_읽는다() {
        DuelInkTable table = DuelInkTable.get();
        assertThat(table.size()).isGreaterThan(300);
        assertThat(table.skill("rabbit").grade()).isEqualTo("COMMON");
        assertThat(DuelistStats.skillVals(table, null, null)).containsExactly(DuelistStats.flatSkills());
        assertThat(DuelistStats.lostPoints(new double[]{21, 3, 6})).containsExactly(40, 14, 6);
        assertThat(DuelistStats.lostPoints(new double[]{12, 13, 5})).containsExactly(30, 20, 10);
        assertThat(DuelistStats.inkMatch(table, "rhino", "rhino")).isEqualTo(2);
        assertThat(DuelistStats.inkMatch(table, "rhino", null)).isEqualTo(0);
        assertThat(DuelRules.bagCard("evo")).isFalse();
        assertThat(DuelRules.bagCard("border")).isTrue();
        assertThat(DuelRules.bagCard("nope")).isFalse();
        assertThat(List.copyOf(DuelRules.CARDS.keySet())).hasSize(36);
    }
}
