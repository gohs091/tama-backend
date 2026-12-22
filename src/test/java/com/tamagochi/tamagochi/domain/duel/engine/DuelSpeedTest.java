package com.tamagochi.tamagochi.domain.duel.engine;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DuelSpeedTest {

    @Test
    void 한_판_계산_시간() throws Exception {
        DuelReferenceTest.load();
        List<JudgePlayer[]> brain = new ArrayList<>();
        List<Integer> seeds = new ArrayList<>();
        for (JsonNode c : DuelReferenceTest.ref.get("cases")) {
            if (c.get("ctl") != null) continue;
            brain.add(new JudgePlayer[]{DuelReferenceTest.player(c.get("players").get(0)), DuelReferenceTest.player(c.get("players").get(1))});
            seeds.add(c.get("seed").asInt());
        }
        for (int w = 0; w < 3; w++) for (int k = 0; k < brain.size(); k++) DuelJudge.duel(brain.get(k)[0], brain.get(k)[1], seeds.get(k));
        long worst = 0, total = 0;
        int n = 0, turns = 0;
        for (int round = 0; round < 3; round++) {
            for (int k = 0; k < brain.size(); k++) {
                long t0 = System.nanoTime();
                DuelRaw.Duel d = DuelJudge.duel(brain.get(k)[0], brain.get(k)[1], seeds.get(k));
                long dt = System.nanoTime() - t0;
                total += dt;
                worst = Math.max(worst, dt);
                turns += d.turns();
                n++;
            }
        }
        double avgMs = total / 1e6 / n, worstMs = worst / 1e6;
        System.out.printf("[듀얼 속도] 두뇌 둘인 판 %d판 × 3번: 한 판 평균 %.2fms · 가장 느린 판 %.2fms · 판마다 평균 %.1f턴%n", brain.size(), avgMs, worstMs, (double) turns / n);
        assertThat(avgMs).isLessThan(100);
    }
}
