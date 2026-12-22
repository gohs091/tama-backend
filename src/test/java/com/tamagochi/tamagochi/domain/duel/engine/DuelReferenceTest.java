package com.tamagochi.tamagochi.domain.duel.engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

import static org.assertj.core.api.Assertions.assertThat;

class DuelReferenceTest {

    static final ObjectMapper OM = new ObjectMapper();
    static JsonNode ref, matches;

    static JsonNode readGz(String path) throws IOException {
        try (InputStream in = new GZIPInputStream(DuelReferenceTest.class.getResourceAsStream(path))) {
            return OM.readTree(in);
        }
    }

    @BeforeAll
    static void load() throws IOException {
        ref = readGz("/duel/engine/reference-duels-40.json.gz");
        matches = readGz("/duel/engine/reference-matches-40.json.gz");
    }

    static JudgePlayer player(JsonNode n) {
        return OM.convertValue(n, JudgePlayer.class);
    }

    static JsonNode norm(JsonNode n) {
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
            for (Map.Entry<String, JsonNode> e : n.properties()) {
                o.set(e.getKey(), norm(e.getValue()));
            }
            return o;
        }
        return n;
    }

    static String firstDiff(String path, JsonNode a, JsonNode b) {
        if (a.equals(b)) return null;
        if (a.isObject() && b.isObject()) {
            List<String> keys = new ArrayList<>();
            a.fieldNames().forEachRemaining(keys::add);
            b.fieldNames().forEachRemaining(k -> { if (!keys.contains(k)) keys.add(k); });
            for (String k : keys) {
                JsonNode x = a.get(k), y = b.get(k);
                if (x == null || y == null) return path + "." + k + ": " + x + " ≠ " + y;
                String d = firstDiff(path + "." + k, x, y);
                if (d != null) return d;
            }
        }
        if (a.isArray() && b.isArray()) {
            for (int i = 0; i < Math.min(a.size(), b.size()); i++) {
                String d = firstDiff(path + "[" + i + "]", a.get(i), b.get(i));
                if (d != null) return d;
            }
            if (a.size() != b.size()) return path + " 길이 " + a.size() + " ≠ " + b.size();
        }
        return path + ": " + a + " ≠ " + b;
    }

    static DuelRaw.Duel run(JsonNode c) {
        JudgePlayer a = player(c.get("players").get(0)), b = player(c.get("players").get(1));
        JsonNode ctl = c.get("ctl");
        String c0 = ctl == null ? "brain" : ctl.get(0).asText(), c1 = ctl == null ? "brain" : ctl.get(1).asText();
        return DuelJudge.duel(a, b, c.get("seed").asInt(), DuelJudge.ctl(c0), DuelJudge.ctl(c1));
    }

    @Test
    void 기대값_파일의_모든_판이_턴_목록까지_같다() {
        JsonNode cases = ref.get("cases");
        assertThat(cases.size()).isEqualTo(388);
        int same = 0;
        List<String> diffs = new ArrayList<>();
        for (int k = 0; k < cases.size(); k++) {
            JsonNode c = cases.get(k);
            DuelRaw.Duel raw = run(c);
            ObjectNode got = (ObjectNode) OM.valueToTree(raw);
            got.remove("detail");
            String d = firstDiff("", norm(got), norm(c.get("expected")));
            if (d == null) same++;
            else diffs.add("#" + k + " " + c.path("tag").asText("") + " seed " + c.get("seed") + ": " + d);
            assertThat(raw.detail()).hasSize(raw.log().size());
        }
        assertThat(diffs).as("다른 판 %d개", diffs.size()).isEmpty();
        assertThat(same).isEqualTo(388);
    }

    @Test
    void 화면이_받는_모양도_프론트_judgeDuel_과_같다() {
        JsonNode cases = ref.get("cases");
        assertThat(matches.size()).isEqualTo(cases.size());
        List<String> diffs = new ArrayList<>();
        List<DuelMatchView.Look> none = List.of(DuelMatchView.Look.EMPTY, DuelMatchView.Look.EMPTY, DuelMatchView.Look.EMPTY);
        for (int k = 0; k < cases.size(); k++) {
            JsonNode c = cases.get(k);
            JudgePlayer a = player(c.get("players").get(0)), b = player(c.get("players").get(1));
            JsonNode ctl = c.get("ctl");
            String c0 = ctl == null ? "brain" : ctl.get(0).asText(), c1 = ctl == null ? "brain" : ctl.get(1).asText();
            int seed = c.get("seed").asInt();
            String id = "dev-" + seed + "-" + String.join(".", a.deck()) + "-" + String.join(".", b.deck());
            DuelMatchView.Match m = DuelJudge.judgeDuel(id, a, b, new DuelMatchView.Face("나", none), new DuelMatchView.Face("상대", none), seed,
                    DuelJudge.ctl(c0), DuelJudge.ctl(c1));
            String d = firstDiff("", norm(OM.valueToTree(m)), norm(matches.get(k)));
            if (d != null) diffs.add("#" + k + " seed " + seed + ": " + d);
        }
        assertThat(diffs).as("다른 판 %d개", diffs.size()).isEmpty();
    }

    @Test
    void 판_번호를_바꾸면_달라진다() {
        int changed = 0;
        for (int k = 0; k < 20; k++) {
            JsonNode c = ref.get("cases").get(k);
            ObjectNode moved = c.deepCopy();
            moved.put("seed", c.get("seed").asInt() + 1);
            ObjectNode got = (ObjectNode) OM.valueToTree(run(moved));
            got.remove("detail");
            if (firstDiff("", norm(got), norm(c.get("expected"))) != null) changed++;
        }
        assertThat(changed).isGreaterThan(0);
    }

    @Test
    void 기대값_파일의_rule_이_서버_숫자와_같다() {
        JsonNode rule = ref.get("rule");
        assertThat(rule.get("mem")).isEqualTo(OM.valueToTree(Map.of("start", DuelRules.MEM_START, "income", DuelRules.MEM_INCOME, "cap", DuelRules.MEM_CAP, "loseBonus", DuelRules.MEM_LOSE_BONUS)));
        assertThat(rule.get("factionDiscount").asInt()).isEqualTo(DuelRules.FACTION_DISCOUNT);
        assertThat(rule.get("lead").asText()).isEqualTo(DuelRules.LEAD.name().toLowerCase());
        assertThat(rule.get("leadSalt").asInt()).isEqualTo(DuelRules.LEAD_SALT);
        assertThat(rule.get("discountFrom").asInt()).isEqualTo(DuelRules.DISCOUNT_FROM);
        assertThat(norm(rule.get("guardLeak"))).isEqualTo(norm(OM.valueToTree(DuelRules.GUARD_LEAK)));
        assertThat(norm(rule.get("lp"))).isEqualTo(norm(OM.valueToTree(DuelRules.LOST_POINTS.get("even"))));
        List<String> ids = new ArrayList<>();
        rule.get("cards").fieldNames().forEachRemaining(ids::add);
        assertThat(ids).containsExactlyInAnyOrderElementsOf(DuelRules.CARDS.keySet());
        for (String id : ids) {
            JsonNode want = rule.get("cards").get(id);
            DuelRules.CardRule c = DuelRules.card(id);
            assertThat(c.c()).as(id).isEqualTo(want.get("c").asInt());
            assertThat(c.cd()).as(id).isEqualTo(want.get("cd").asInt());
            assertThat(c.max()).as(id).isEqualTo(want.get("max").asInt());
            assertThat(c.p()).as(id).isEqualTo(want.has("p") ? want.get("p").asDouble() : null);
            assertThat(c.p2()).as(id).isEqualTo(want.has("p2") ? want.get("p2").asDouble() : null);
            assertThat(c.life()).as(id).isEqualTo(want.has("life") ? want.get("life").asInt() : null);
            assertThat(c.need()).as(id).isEqualTo(want.has("need") ? want.get("need").asInt() : null);
            assertThat(c.passive()).as(id).isEqualTo(want.path("passive").asBoolean(false) || want.path("passive").asInt(0) == 1);
            assertThat(c.body()).as(id).isEqualTo(want.has("body") ? want.get("body").asText() : null);
            assertThat(c.f()).as(id).isEqualTo(want.has("f") ? want.get("f").asText() : null);
            assertThat(c.to()).as(id).isEqualTo(want.has("to") ? want.get("to").asText() : null);
            assertThat(c.sk()).as(id).isEqualTo(want.has("sk") ? want.get("sk").asText() : null);
            assertThat(c.kind()).as(id).isEqualTo(want.has("kind") ? want.get("kind").asText() : null);
        }
        for (String plan : DuelRules.PLAN_NAMES) {
            assertThat(norm(rule.get("plans").get(plan))).as(plan).isEqualTo(norm(OM.valueToTree(DuelRules.PLANS.get(plan))));
        }
        JsonNode brain = rule.get("brain");
        assertThat(new int[]{brain.get("foeOn").asInt(), brain.get("unknown").asInt(), brain.get("kill").asInt(), brain.get("second").asInt(),
                brain.get("keep").asInt(), brain.get("poison").asInt(), brain.get("rust").asInt(), brain.get("curse").asInt(), brain.get("ramp").asInt(),
                brain.get("top").asInt()})
                .containsExactly(DuelRules.BRAIN_FOE_ON, DuelRules.BRAIN_UNKNOWN, DuelRules.BRAIN_KILL, DuelRules.BRAIN_SECOND, DuelRules.BRAIN_KEEP,
                        DuelRules.BRAIN_POISON, DuelRules.BRAIN_RUST, DuelRules.BRAIN_CURSE, DuelRules.BRAIN_RAMP, DuelRules.BRAIN_TOP);
        JsonNode fx = rule.get("fx");
        assertThat(fx.get("low").asInt()).isEqualTo(DuelRules.FX_LOW);
        assertThat(fx.get("coinSalt").asInt()).isEqualTo(DuelRules.FX_COIN_SALT);
        assertThat(fx.get("jackSalt").asInt()).isEqualTo(DuelRules.FX_JACK_SALT);
        assertThat(fx.get("floor").asInt()).isEqualTo(DuelRules.FX_FLOOR);
        for (String g : List.of("COMMON", "RARE", "LEGEND")) {
            assertThat(fx.get("attach").get(g).asInt()).isEqualTo(DuelRules.FX_ATTACH.get(g));
            for (int tier = 1; tier <= 3; tier++) assertThat(fx.get("weight").get(g).get(String.valueOf(tier)).asInt()).isEqualTo(DuelRules.FX_WEIGHT.get(g)[tier - 1]);
        }
        for (int tier = 1; tier <= 3; tier++) assertThat(fx.get("cut").get(String.valueOf(tier)).asInt()).isEqualTo(DuelRules.FX_CUT[tier - 1]);
        List<String> cutOn = new ArrayList<>();
        fx.get("cutOn").fieldNames().forEachRemaining(cutOn::add);
        assertThat(cutOn).containsExactlyInAnyOrderElementsOf(DuelRules.FX_CUT_ON.keySet());
    }

    @Test
    void 기대값의_끄적이마다_기술_숫자_타입이_프로필_식과_같다() {
        DuelInkTable table = DuelInkTable.get();
        for (JsonNode c : ref.get("cases")) {
            for (int i = 0; i < 2; i++) {
                JsonNode prof = c.get("profiles").get(i), p = c.get("players").get(i);
                List<String> lineage = new ArrayList<>();
                prof.get("lineage").forEach(x -> lineage.add(x.isNull() ? null : x.asText()));
                List<DuelistStats.GrowStats> grown = new ArrayList<>();
                prof.get("grown").forEach(g -> grown.add(new DuelistStats.GrowStats(g.get("might").asDouble(), g.get("weight").asDouble(), g.get("speed").asDouble())));
                DuelFx[] fx = null;
                if (prof.hasNonNull("fx")) {
                    fx = new DuelFx[3];
                    for (int st = 0; st < 3; st++) {
                        JsonNode f = prof.get("fx").get(st);
                        fx[st] = f == null || f.isNull() ? null : OM.convertValue(f, DuelFx.class);
                    }
                }
                DuelistStats.Stats st = DuelistStats.duelistStats(table, new DuelistStats.Profile(lineage, grown, prof.path("noZero").asBoolean(false)), fx);
                assertThat(norm(OM.valueToTree(st.sv()))).isEqualTo(norm(p.get("sv")));
                assertThat(norm(OM.valueToTree(st.types()))).isEqualTo(norm(p.get("types")));
                assertThat(norm(OM.valueToTree(st.ink()))).isEqualTo(norm(p.get("ink")));
                assertThat(norm(OM.valueToTree(st.inkFam()))).isEqualTo(norm(p.get("inkFam")));
                assertThat(norm(OM.valueToTree(st.inkRegion()))).isEqualTo(norm(p.get("inkRegion")));
                assertThat(st.inkMatch()).isEqualTo(p.path("inkMatch").asInt(0));
                ObjectNode bare = ((ObjectNode) p.deepCopy());
                bare.remove("lp");
                bare.remove("evoCost");
                Fighter f = player(bare).fighter();
                assertThat(norm(OM.valueToTree(f.lp()))).isEqualTo(norm(p.get("lp")));
                assertThat(norm(OM.valueToTree(f.evoCost()))).isEqualTo(norm(p.get("evoCost")));
            }
        }
    }
}
