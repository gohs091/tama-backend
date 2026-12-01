package com.tamagochi.tamagochi.service.duel;

import com.tamagochi.tamagochi.service.duel.DuelLeaguePlan.Format;
import com.tamagochi.tamagochi.service.duel.DuelLeaguePlan.Game;
import com.tamagochi.tamagochi.service.duel.DuelLeaguePlan.Outcome;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/** 매일 대회의 진행 (순수 계산): 인원마다의 방식 · 판 수, 짝 · 부전승 · 순위 · 결선, 같은 씨앗이면 같은 대회 */
class DuelLeaguePlanTest {

    /** 판 번호로 정하는 가짜 판 (센 사람이 이기기 쉽다: 번호가 작을수록 세다) */
    static DuelLeaguePlan.Judge judge() {
        return (a, b, seed) -> {
            SplittableRandom r = new SplittableRandom(seed);
            boolean aWins = r.nextInt(100) < 50 + (b - a) * 2;
            int win = r.nextInt(1, 40), lose = -r.nextInt(0, 10);
            return aWins ? new DuelLeaguePlan.Result(0, win, lose, null) : new DuelLeaguePlan.Result(1, lose, win, null);
        };
    }

    @Test
    @DisplayName("인원마다의 방식: 2 결승 · 3~4 리그 · 5~8 스위스3+4강 · 9~16 스위스4+4강 · 17~32 스위스4+8강")
    void formats() {
        assertThat(Format.of(2)).isEqualTo(new Format("FINAL_ONLY", 0, 2));
        assertThat(Format.of(3)).isEqualTo(new Format("ROUND_ROBIN", 0, 0));
        assertThat(Format.of(4)).isEqualTo(new Format("ROUND_ROBIN", 0, 0));
        assertThat(Format.of(5)).isEqualTo(new Format("SWISS", 3, 4));
        assertThat(Format.of(8)).isEqualTo(new Format("SWISS", 3, 4));
        assertThat(Format.of(9)).isEqualTo(new Format("SWISS", 4, 4));
        assertThat(Format.of(16)).isEqualTo(new Format("SWISS", 4, 4));
        assertThat(Format.of(17)).isEqualTo(new Format("SWISS", 4, 8));
        assertThat(Format.of(32)).isEqualTo(new Format("SWISS", 4, 8));
    }

    @Test
    @DisplayName("2 ~ 32명 · 씨앗 여럿: 모두 한 판 이상 · 많아야 7판, 순위는 모두 한 번씩, 결승 승자가 1위, 같은 씨앗이면 같은 대회")
    void allSizes() {
        for (int n = 2; n <= 32; n++) {
            int maxAllowed = switch (Format.of(n).kind()) {
                case "FINAL_ONLY" -> 1;
                case "ROUND_ROBIN" -> n - 1;
                default -> Format.of(n).swissRounds() + (Format.of(n).cut() == 8 ? 3 : 2);
            };
            for (long seed = 1; seed <= 30; seed++) {
                Outcome o = DuelLeaguePlan.run(n, seed * 7919, judge());
                int[] per = DuelLeaguePlan.gamesPerPlayer(o, n);
                for (int p = 0; p < n; p++) {
                    assertThat(per[p]).as("n=%d seed=%d p=%d", n, seed, p).isBetween(1, Math.min(7, maxAllowed));
                }
                assertThat(Arrays.stream(o.ranking()).sorted().toArray()).isEqualTo(IntStream.range(0, n).toArray());
                if (o.format().cut() > 0) {
                    Game last = o.games().get(o.games().size() - 1);
                    assertThat(last.stage()).isEqualTo("FINAL");
                    assertThat(o.ranking()[0]).isEqualTo(last.winnerPlayer());
                }
                // 같은 씨앗 → 같은 대회
                Outcome again = DuelLeaguePlan.run(n, seed * 7919, judge());
                assertThat(again.games()).isEqualTo(o.games());
            }
        }
    }

    @Test
    @DisplayName("스위스: 판마다 모두 한 번씩(홀수면 한 사람 부전승, 같은 사람이 두 번 쉬지 않음), 다시 만나지 않는다")
    void swissPairing() {
        for (int n : new int[]{5, 7, 8, 9, 13, 16, 17, 25, 32}) {
            for (long seed = 1; seed <= 40; seed++) {
                Outcome o = DuelLeaguePlan.run(n, seed, judge());
                Set<String> met = new HashSet<>();
                int[] byes = new int[n];
                for (int round = 1; round <= o.format().swissRounds(); round++) {
                    int r = round;
                    List<Game> gs = o.games().stream().filter(g -> g.stage().equals("SWISS") && g.round() == r).toList();
                    Set<Integer> seen = new HashSet<>();
                    for (Game g : gs) {
                        assertThat(seen.add(g.a())).isTrue();
                        if (g.bye()) { byes[g.a()]++; continue; }
                        assertThat(seen.add(g.b())).isTrue();
                        String k = Math.min(g.a(), g.b()) + "-" + Math.max(g.a(), g.b());
                        assertThat(met.add(k)).as("n=%d seed=%d round=%d rematch %s", n, seed, round, k).isTrue();
                    }
                    assertThat(seen).hasSize(n);
                    assertThat(gs.stream().filter(Game::bye).count()).isEqualTo(n % 2);
                }
                for (int b : byes) assertThat(b).isLessThanOrEqualTo(1);
            }
        }
    }

    @Test
    @DisplayName("결선: 8강은 1-8 · 4-5 · 2-7 · 3-6, 위 시드가 앞자리, 진 사람끼리는 예선 순위로")
    void bracket() {
        Outcome o = DuelLeaguePlan.run(20, 42, judge());
        List<Game> qf = o.games().stream().filter(g -> g.stage().equals("FINAL") && g.round() == 1).toList();
        assertThat(qf).hasSize(4);
        int[] seedOf = new int[20];
        for (DuelLeaguePlan.Standing s : o.standings()) seedOf[s.player()] = s.seed();
        assertThat(qf.stream().map(g -> seedOf[g.a()] + "-" + seedOf[g.b()]).toList()).containsExactly("1-8", "4-5", "2-7", "3-6");
        assertThat(o.games().stream().filter(g -> g.stage().equals("FINAL")).count()).isEqualTo(7);
        // 5 ~ 8위는 8강에서 진 넷, 예선 순위 순
        List<Integer> qfLosers = qf.stream().map(g -> g.winnerPlayer() == g.a() ? g.b() : g.a()).toList();
        int[] r = o.ranking();
        assertThat(new HashSet<>(List.of(r[4], r[5], r[6], r[7]))).isEqualTo(new HashSet<>(qfLosers));
        int[] swissRank = new int[20];
        for (DuelLeaguePlan.Standing s : o.standings()) swissRank[s.player()] = s.swissRank();
        assertThat(swissRank[r[4]]).isLessThan(swissRank[r[5]]);
        // 9위부터는 예선 순위
        for (int k = 9; k < 20; k++) assertThat(swissRank[r[k]]).isGreaterThan(swissRank[r[k - 1]]);
    }

    @Test
    @DisplayName("리그(3 · 4명): 모든 짝이 한 번씩, 순위는 승수 → 하트 차이. 결승 한 판(2명)")
    void roundRobinAndFinal() {
        Outcome o3 = DuelLeaguePlan.run(3, 5, judge());
        assertThat(o3.games()).hasSize(3);
        assertThat(o3.games().stream().map(g -> Math.min(g.a(), g.b()) + "-" + Math.max(g.a(), g.b())).toList()).containsExactlyInAnyOrder("0-1", "0-2", "1-2");
        Outcome o4 = DuelLeaguePlan.run(4, 5, judge());
        assertThat(o4.games()).hasSize(6);
        DuelLeaguePlan.Standing first = o4.standings().get(o4.ranking()[0]), second = o4.standings().get(o4.ranking()[1]);
        assertThat(first.wins() > second.wins() || (first.wins() == second.wins() && first.diff() >= second.diff())).isTrue();

        Outcome o2 = DuelLeaguePlan.run(2, 5, judge());
        assertThat(o2.games()).hasSize(1);
        assertThat(o2.games().get(0).stage()).isEqualTo("FINAL");
        assertThat(o2.ranking()[0]).isEqualTo(o2.games().get(0).winnerPlayer());
    }

    @Test
    @DisplayName("하트 차이는 화면 하트(0 아래는 0)로 센다")
    void diffUsesShownHearts() {
        Outcome o = DuelLeaguePlan.run(2 + 1, 1, (a, b, s) -> new DuelLeaguePlan.Result(0, 10, -50, null));   // 늘 앞자리가 10:0 으로 이긴다
        int total = 0;
        for (DuelLeaguePlan.Standing s : o.standings()) {
            assertThat(Math.abs(s.diff())).isLessThanOrEqualTo(20);
            total += s.diff();
        }
        assertThat(total).isZero();
    }
}
