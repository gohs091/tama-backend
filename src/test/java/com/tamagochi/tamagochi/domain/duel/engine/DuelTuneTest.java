package com.tamagochi.tamagochi.domain.duel.engine;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 드래프트 판의 규칙 (DuelTune.DRAFT, 주인 12/2): 진화는 연필심 0 · 진화하면 칸 닫힘(스케치 4번 · 완성작 4 · 5번) · 한 턴 3장 (늘 켜짐 포함).
 * 손잡이를 안 켠 판(NONE)은 예전 판과 같다 (기대값 파일 시험이 따로 본다).
 */
class DuelTuneTest {

    static List<JudgePlayer[]> pairs() throws Exception {
        JsonNode ref = DuelReferenceTest.readGz("/duel/engine/reference-duels-40.json.gz");
        List<JudgePlayer[]> out = new ArrayList<>();
        for (JsonNode c : ref.get("cases")) {
            if (c.get("ctl") != null) continue;
            out.add(new JudgePlayer[]{DuelReferenceTest.player(c.get("players").get(0)), DuelReferenceTest.player(c.get("players").get(1))});
            if (out.size() >= 40) break;
        }
        return out;
    }

    @Test
    void draftRules() throws Exception {
        int n = 0;
        for (JudgePlayer[] p : pairs()) {
            for (DuelBrain.Ctl c : List.of(DuelBrain.AUTO, DuelBrain.BRAIN)) {
                DuelRaw.Duel d = DuelJudge.duel(p[0], p[1], 7 + n++, c, c, DuelTune.DRAFT);
                assertThat(d.paid()).containsExactly(0, 0); // 진화 연필심 0
                for (DuelRaw.Turn t : d.log()) {
                    if (t.arm() == null) continue;
                    for (int i = 0; i < 2; i++) {
                        assertThat(t.arm().get(i).size()).as("고른 계책 3장 이하").isLessThanOrEqualTo(3);
                        List<String> deck = p[i].deck();
                        for (String id : t.arm().get(i)) {
                            int k = deck.indexOf(id);
                            assertThat(DuelTune.DRAFT.locked(k, t.st()[i])).as("닫힌 칸 %s (모습 %d)", k + 1, t.st()[i]).isFalse();
                        }
                    }
                }
            }
        }
    }

    @Test
    void lockedSlots() {
        assertThat(DuelTune.DRAFT.locked(3, 0)).isFalse();
        assertThat(DuelTune.DRAFT.locked(3, 1)).isTrue();
        assertThat(DuelTune.DRAFT.locked(4, 1)).isFalse();
        assertThat(DuelTune.DRAFT.locked(4, 2)).isTrue();
        assertThat(DuelTune.DRAFT.locked(2, 2)).isFalse();
        assertThat(DuelTune.NONE.locked(4, 2)).isFalse();
    }
}
