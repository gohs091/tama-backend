package com.tamagochi.tamagochi.service.duel;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamagochi.tamagochi.domain.duel.engine.DuelInkTable;
import com.tamagochi.tamagochi.domain.duel.engine.DuelJudge;
import com.tamagochi.tamagochi.domain.duel.engine.DuelRaw;
import com.tamagochi.tamagochi.domain.duel.engine.JudgePlayer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 듀얼 프로필 → 판정 값이 프론트 PR #181(src/duel/live/duelLive.ts 의 readProfile · liveMe)과 같은지.
 * 기대값(live-profiles-181.json)은 /api/duel/me 모양의 프로필 여덟을 프론트 liveMe 로 돌린 값과, 그 끄적이들을 서로 붙인 56판의 결과다.
 */
class DuelFightersTest {

    static final ObjectMapper OM = new ObjectMapper().findAndRegisterModules();
    static JsonNode golden;

    @BeforeAll
    static void load() throws IOException {
        try (InputStream in = DuelFightersTest.class.getResourceAsStream("/duel/engine/live-profiles-181.json")) {
            golden = OM.readTree(in);
        }
    }

    static DuelFighters.Me me(int k) {
        DuelViews.Profile p = OM.convertValue(golden.get("profiles").get(k).get("raw"), DuelViews.Profile.class);
        return DuelFighters.me(p, DuelInkTable.get());
    }

    @Test
    void 프로필에서_판정_값까지_프론트와_같다() {
        JsonNode profiles = golden.get("profiles");
        assertThat(profiles.size()).isEqualTo(8);
        for (int k = 0; k < profiles.size(); k++) {
            JsonNode want = profiles.get(k).get("stats");
            DuelFighters.Me me = me(k);
            JsonNode got = OM.valueToTree(me.player());
            for (String f : List.of("types", "sv", "ink", "inkMatch", "body", "faction", "fam", "fx", "inkFam", "inkRegion", "grown")) {
                assertThat(DuelReferenceNorm.norm(got.get(f))).as("#" + k + " " + f).isEqualTo(DuelReferenceNorm.norm(want.get(f)));
            }
            assertThat(me.player().noZero()).isEqualTo(want.get("noZero").asBoolean());
        }
    }

    @Test
    void 기록이_없는_모습은_잉크_없음_효과_없음() {
        DuelFighters.Me me = me(1); // 완성작이지만 모습 기록이 없다 (잉크가 와도 쓰지 않는다)
        assertThat(me.profile().lineage()).containsExactly(null, null);
        assertThat(me.fx()).containsExactly(null, null, null);
        assertThat(me.player().body()).isEqualTo("NONE");
        assertThat(me.player().types()).containsExactly("B", "B", "B"); // 지금까지 키운 것: 사냥 10 · 트레이닝 2 · 고기 3
    }

    @Test
    void 알_끄적이_없음은_못_나간다() {
        DuelViews.Profile egg = new DuelViews.Profile(false, "EGG", null, Arrays.asList(null, null), List.of(), null);
        assertThat(DuelFighters.me(egg, DuelInkTable.get())).isNull();
        assertThat(DuelFighters.me(null, DuelInkTable.get())).isNull();
    }

    @Test
    void 서로_붙인_판이_프론트와_같다() {
        for (JsonNode d : golden.get("duels")) {
            JudgePlayer a = me(d.get("a").asInt()).with(strings(d.get("deckA")), d.get("planA").asText());
            JudgePlayer b = me(d.get("b").asInt()).with(strings(d.get("deckB")), d.get("planB").asText());
            DuelRaw.Duel r = DuelJudge.duel(a, b, d.get("seed").asInt());
            String tag = d.get("a") + " 대 " + d.get("b");
            assertThat(r.win()).as(tag).isEqualTo(d.get("win").asInt());
            assertThat(r.turns()).as(tag).isEqualTo(d.get("turns").asInt());
            assertThat(r.life()).as(tag).containsExactly(d.get("life").get(0).asInt(), d.get("life").get(1).asInt());
        }
    }

    @Test
    void 효과_운과_가방() {
        assertThat(DuelFighters.fxRolls(0, 0)).containsExactly(0, 0);
        assertThat(DuelFighters.fxRolls(0.4182, 0.9031)).containsExactly(41, 903);
        assertThat(DuelFighters.fxRolls(0.99999, 0.99999)).containsExactly(99, 999);
        assertThat(DuelFighters.fxRolls(1, -1)).containsExactly(99, 0);
        assertThat(DuelFighters.readyDeck(List.of("border", "scribble", "skB", "shadow", "lastStand"), "NONE")).hasSize(5);
        assertThat(DuelFighters.readyDeck(Arrays.asList("border", null, "skB", "shadow", "lastStand"), "NONE")).isNull();      // 빈 주머니
        assertThat(DuelFighters.readyDeck(List.of("border", "border", "skB", "shadow", "lastStand"), "NONE")).isNull();      // 두 번
        assertThat(DuelFighters.readyDeck(List.of("dash", "scribble", "skB", "shadow", "lastStand"), "NONE")).isNull();      // 몸이 안 맞음
        assertThat(DuelFighters.readyDeck(List.of("dash", "scribble", "skB", "shadow", "lastStand"), "QUAD")).hasSize(5);
        assertThat(DuelFighters.readyDeck(List.of("evo", "scribble", "skB", "shadow", "lastStand"), "NONE")).isNull();       // 가방에 안 넣는 것
        assertThat(DuelFighters.readyDeck(List.of("nope", "scribble", "skB", "shadow", "lastStand"), "NONE")).isNull();      // 판정이 모르는 것
        assertThat(DuelMatchService.planOf("save")).isEqualTo("save");
        assertThat(DuelMatchService.planOf("wat")).isEqualTo("allin");
        assertThat(DuelMatchService.planOf(null)).isEqualTo("allin");
    }

    private static List<String> strings(JsonNode a) {
        List<String> out = new ArrayList<>();
        a.forEach(x -> out.add(x.asText()));
        return out;
    }
}
