package com.tamagochi.tamagochi.domain.duel.engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.tamagochi.tamagochi.domain.away.AwayStoryTeller;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 하루 이야기의 한 줄을 프론트와 맞춰 보기: 판정 기대값 파일의 388판마다 프론트가 낸
 * need(턴마다 "그 한 장이 없었으면 못 이겼을 계책")와 stories(그 판에 맞는 줄 전부)를 적은 파일(away-stories-40.json,
 * 프론트 src/duel/dev/__fixtures__/away-stories.json 과 같은 파일)과 서버가 낸 것이 한 줄도 다르지 않은지 본다.
 * 줄 · 까닭의 규칙을 바꾸면 프론트에서 기대값을 새로 만들어(AWAY_FIXTURE=write) 이 파일도 바꾼다.
 */
class AwayStoryReferenceTest {

    static JsonNode cases, want;

    @BeforeAll
    static void load() throws IOException {
        cases = DuelReferenceTest.readGz("/duel/engine/reference-duels-40.json.gz").get("cases");
        want = DuelReferenceTest.readGz("/duel/engine/away-stories-40.json.gz");
    }

    static DuelJudge.Needed run(JsonNode c) {
        JudgePlayer a = DuelReferenceTest.player(c.get("players").get(0)), b = DuelReferenceTest.player(c.get("players").get(1));
        JsonNode ctl = c.get("ctl");
        String c0 = ctl == null ? "brain" : ctl.get(0).asText(), c1 = ctl == null ? "brain" : ctl.get(1).asText();
        DuelMatchView.Face face = new DuelMatchView.Face("끄적이", List.of(DuelMatchView.Look.EMPTY, DuelMatchView.Look.EMPTY, DuelMatchView.Look.EMPTY));
        return DuelJudge.judgeWithNeed("ref", a, b, face, face, c.get("seed").asInt(), DuelJudge.ctl(c0), DuelJudge.ctl(c1));
    }

    @Test
    void 까닭과_줄이_프론트와_같다() {
        assertThat(cases.size()).isEqualTo(388);
        assertThat(want.size()).isEqualTo(388);
        List<String> diffs = new ArrayList<>();
        int withNeed = 0;
        for (int k = 0; k < cases.size(); k++) {
            DuelJudge.Needed got = run(cases.get(k));
            JsonNode w = want.get(k);
            JsonNode need = DuelReferenceTest.OM.valueToTree(got.need());
            if (!need.equals(w.get("need"))) { diffs.add(k + " need: " + need + " ≠ " + w.get("need")); continue; }
            if (got.need().stream().anyMatch(n -> !n.isEmpty())) withNeed++;
            JsonNode stories = DuelReferenceTest.OM.valueToTree(AwayStoryTeller.stories(got));
            String d = DuelReferenceTest.firstDiff("", DuelReferenceTest.norm(stories), DuelReferenceTest.norm(w.get("stories")));
            if (d != null) diffs.add(k + " stories" + d);
        }
        assertThat(diffs).as("프론트와 다른 판").isEmpty();
        assertThat(withNeed).as("까닭이 된 계책이 있는 판").isGreaterThan(100);
    }

    @Test
    void 까닭을_물어도_판은_그대로다() {
        // need 를 모으는 것이 판정을 바꾸지 않는다: 같은 판의 화면 모양이 judgeDuel 과 같다
        for (int k = 0; k < cases.size(); k += 13) {
            JsonNode c = cases.get(k);
            JudgePlayer a = DuelReferenceTest.player(c.get("players").get(0)), b = DuelReferenceTest.player(c.get("players").get(1));
            JsonNode ctl = c.get("ctl");
            DuelBrain.Ctl c0 = DuelJudge.ctl(ctl == null ? "brain" : ctl.get(0).asText()), c1 = DuelJudge.ctl(ctl == null ? "brain" : ctl.get(1).asText());
            DuelMatchView.Face face = new DuelMatchView.Face("끄적이", List.of(DuelMatchView.Look.EMPTY, DuelMatchView.Look.EMPTY, DuelMatchView.Look.EMPTY));
            JsonNode plain = DuelReferenceTest.OM.valueToTree(DuelJudge.judgeDuel("ref", a, b, face, face, c.get("seed").asInt(), c0, c1));
            JsonNode needed = DuelReferenceTest.OM.valueToTree(run(c).match());
            assertThat(needed).as("판 " + k).isEqualTo(plain);
        }
    }

    @Test
    void 하루의_줄은_겹치지_않게_고른다() {
        List<DuelJudge.Needed> three = List.of(run(cases.get(0)), run(cases.get(0)), run(cases.get(0)));
        List<AwayStoryTeller.Story> day = AwayStoryTeller.day(three);
        List<AwayStoryTeller.Story> all = AwayStoryTeller.stories(three.get(0));
        assertThat(day.get(0)).isEqualTo(all.get(0));
        if (all.size() >= 3) assertThat(day.stream().map(AwayStoryTeller.Story::line).distinct().count()).isEqualTo(3);
        for (AwayStoryTeller.Story s : day) assertThat(all).contains(s);
    }
}
