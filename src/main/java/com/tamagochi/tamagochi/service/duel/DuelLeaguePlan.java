package com.tamagochi.tamagochi.service.duel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * 매일 대회 한 번의 진행 (상태가 없는 순수 계산). 참가자 0 ~ n-1 과 대회 씨앗, 한 판을 두는 judge 를 받아 대진 · 결과 · 마지막 순위를 낸다.
 * 같은 n · 씨앗 · judge 면 같은 대회가 나온다 (서버가 다시 시작해 다시 계산해도 같다).
 *
 * 인원에 따른 진행 ({@link Format#of(int)}): 한 사람이 많아야 7판
 *   2 결승 한 판 · 3 ~ 4 모두 한 번씩(리그) · 5 ~ 8 스위스 3 + 위 4 결선 · 9 ~ 16 스위스 4 + 위 4 결선 · 17 ~ 32 스위스 4 + 위 8 결선
 * 순위(스위스 · 리그): 승수 → 하트 차이 합(화면 하트: 0 아래는 0) → 둘만 같으면 맞대결 → 제비(씨앗으로 섞은 순서).
 * 스위스 짝: 1판은 제비 순서, 그 뒤는 순위가 가까운 사람끼리 다시 만나지 않게(끝까지 찾고, 정 안 되면 다시 만난다). 홀수면 아래부터 한 번씩 부전승(1승, 차이 0).
 * 결선: 1 대 꼴찌 시드(8: 1-8 · 4-5 · 2-7 · 3-6, 4: 1-4 · 2-3), 한 번 지면 끝, 3 · 4위전 없음.
 * 마지막 순위: 우승 · 준우승 · 같은 결선 판에서 진 사람끼리 예선 순위로 · 나머지는 예선 순위. 리그 · 결승 한 판은 그 결과대로.
 */
public final class DuelLeaguePlan {

    private DuelLeaguePlan() {}

    public static final String FINAL_ONLY = "FINAL_ONLY", ROUND_ROBIN = "ROUND_ROBIN", SWISS = "SWISS";
    public static final String STAGE_SWISS = "SWISS", STAGE_LEAGUE = "LEAGUE", STAGE_FINAL = "FINAL";

    /** 진행 방식: kind · 스위스 판 수 · 결선에 오르는 수 */
    public record Format(String kind, int swissRounds, int cut) {
        public static Format of(int n) {
            if (n < 2) throw new IllegalArgumentException("대회는 2명부터: " + n);
            if (n == 2) return new Format(FINAL_ONLY, 0, 2);
            if (n <= 4) return new Format(ROUND_ROBIN, 0, 0);
            if (n <= 8) return new Format(SWISS, 3, 4);
            if (n <= 16) return new Format(SWISS, 4, 4);
            return new Format(SWISS, 4, 8);
        }
    }

    /** 한 판의 결과: winner 0 = a · 1 = b, life 는 판정 값 그대로(0 아래일 수 있다), payload 는 부르는 쪽 것(판 기록 등) */
    public record Result(int winner, int lifeA, int lifeB, Object payload) {}

    /** 한 판을 둔다 (a · b 는 참가자 번호, seed 는 이 판의 판 번호) */
    public interface Judge {
        Result play(int a, int b, int seed);
    }

    /** 대진 한 줄. b = -1 이면 부전승(판 없음, result null). round 는 단계 안에서 1부터, table 은 그 판 안에서 1부터 */
    public record Game(String stage, int round, int table, int a, int b, int seed, Result result) {
        public boolean bye() { return b < 0; }
        /** 이긴 참가자 */
        public int winnerPlayer() { return bye() ? a : (result.winner() == 0 ? a : b); }
        /** 화면 하트 (0 아래는 0): [a, b] */
        public int[] shownLife() { return bye() ? null : new int[]{Math.max(0, result.lifeA()), Math.max(0, result.lifeB())}; }
    }

    /** 예선(리그) 성적. swissRank 1부터. seed 는 결선 시드(1부터, 결선에 못 올랐으면 0) */
    public record Standing(int player, int wins, int losses, int byes, int diff, int swissRank, int seed) {}

    /** 대회 하나: ranking[k] = k+1 위 참가자, standings 는 참가자 번호 순 */
    public record Outcome(Format format, List<Game> games, int[] ranking, List<Standing> standings) {
        public int rankOf(int player) {
            for (int k = 0; k < ranking.length; k++) if (ranking[k] == player) return k + 1;
            return 0;
        }
    }

    /** 대회 씨앗 · 단계 · 판 · 자리 → 이 판의 판 번호 (1 ~ 10억) */
    public static int gameSeed(long leagueSeed, String stage, int round, int table) {
        long h = leagueSeed * 0x9E3779B97F4A7C15L + stage.hashCode() * 0xBF58476D1CE4E5B9L + round * 0x94D049BB133111EBL + table * 1_000_003L;
        h ^= h >>> 31;
        h *= 0x7FB5D329728EA185L;
        h ^= h >>> 27;
        return 1 + (int) Math.floorMod(h, 1_000_000_000L);
    }

    public static Outcome run(int n, long seed, Judge judge) {
        return new Run(n, seed, judge).go();
    }

    /** 한 번의 계산 (상태는 여기에만) */
    private static final class Run {
        final int n;
        final long seed;
        final Judge judge;
        final Format format;
        final int[] lot;            // 참가자 → 제비 자리 (작을수록 앞)
        final int[] wins, losses, byes, diff;
        final Map<Long, Integer> met = new HashMap<>();   // 두 사람 → 이긴 사람
        final List<Game> games = new ArrayList<>();

        Run(int n, long seed, Judge judge) {
            this.n = n;
            this.seed = seed;
            this.judge = judge;
            this.format = Format.of(n);
            this.wins = new int[n];
            this.losses = new int[n];
            this.byes = new int[n];
            this.diff = new int[n];
            List<Integer> order = new ArrayList<>();
            for (int p = 0; p < n; p++) order.add(p);
            SplittableRandom r = new SplittableRandom(seed);
            for (int k = n - 1; k > 0; k--) java.util.Collections.swap(order, k, r.nextInt(k + 1));
            this.lot = new int[n];
            for (int k = 0; k < n; k++) lot[order.get(k)] = k;
        }

        static long key(int a, int b) {
            return a < b ? ((long) a << 32) | b : ((long) b << 32) | a;
        }

        boolean met(int a, int b) {
            return met.containsKey(key(a, b));
        }

        /** 한 판을 두고 예선 성적에 넣는다 (count=false 면 결선: 성적에 넣지 않는다) */
        Game play(String stage, int round, int table, int a, int b, boolean count) {
            int s = gameSeed(seed, stage, round, table);
            Result res = judge.play(a, b, s);
            Game g = new Game(stage, round, table, a, b, s, res);
            games.add(g);
            if (count) {
                int w = g.winnerPlayer(), l = w == a ? b : a;
                int[] life = g.shownLife();
                int d = life[0] - life[1];
                wins[w]++;
                losses[l]++;
                diff[a] += d;
                diff[b] -= d;
                met.put(key(a, b), w);
            }
            return g;
        }

        void bye(String stage, int round, int table, int p) {
            games.add(new Game(stage, round, table, p, -1, 0, null));
            wins[p]++;
            byes[p]++;
        }

        /** 예선 순위 (앞이 위) */
        List<Integer> standing() {
            List<Integer> out = new ArrayList<>();
            for (int p = 0; p < n; p++) out.add(p);
            out.sort(Comparator.<Integer>comparingInt(p -> -wins[p]).thenComparingInt(p -> -diff[p]).thenComparingInt(p -> lot[p]));
            // 둘만 같으면 맞대결
            for (int k = 0; k + 1 < out.size(); ) {
                int e = k;
                while (e + 1 < out.size() && wins[out.get(e + 1)] == wins[out.get(k)] && diff[out.get(e + 1)] == diff[out.get(k)]) e++;
                if (e == k + 1) {
                    int x = out.get(k), y = out.get(k + 1);
                    Integer w = met.get(key(x, y));
                    if (w != null && w == y) java.util.Collections.swap(out, k, k + 1);
                }
                k = e + 1;
            }
            return out;
        }

        Outcome go() {
            return switch (format.kind()) {
                case FINAL_ONLY -> finalOnly();
                case ROUND_ROBIN -> roundRobin();
                default -> swiss();
            };
        }

        Outcome finalOnly() {
            int a = lot[0] == 0 ? 0 : 1, b = 1 - a;
            Game g = play(STAGE_FINAL, 1, 1, a, b, false);
            int w = g.winnerPlayer();
            int[] ranking = {w, w == a ? b : a};
            List<Standing> st = new ArrayList<>();
            for (int p = 0; p < n; p++) st.add(new Standing(p, 0, 0, 0, 0, 0, p == a ? 1 : 2));
            return new Outcome(format, List.copyOf(games), ranking, st);
        }

        /** 모두 한 번씩 (원 돌리기: 홀수면 빈자리를 하나 둔다, 빈자리와 짝이면 쉰다) */
        Outcome roundRobin() {
            List<Integer> order = new ArrayList<>();
            for (int p = 0; p < n; p++) order.add(p);
            order.sort(Comparator.comparingInt(p -> lot[p]));
            if (order.size() % 2 == 1) order.add(-1);
            int m = order.size();
            for (int round = 1; round < m; round++) {
                int table = 0;
                for (int k = 0; k < m / 2; k++) {
                    int x = order.get(k), y = order.get(m - 1 - k);
                    if (x < 0 || y < 0) continue;
                    play(STAGE_LEAGUE, round, ++table, lot[x] < lot[y] ? x : y, lot[x] < lot[y] ? y : x, true);
                }
                order.add(1, order.remove(m - 1));   // 첫 자리는 두고 나머지를 돌린다
            }
            List<Integer> s = standing();
            return new Outcome(format, List.copyOf(games), s.stream().mapToInt(Integer::intValue).toArray(), standings(s, Map.of()));
        }

        Outcome swiss() {
            for (int round = 1; round <= format.swissRounds(); round++) {
                List<Integer> order;
                if (round == 1) {
                    order = new ArrayList<>();
                    for (int p = 0; p < n; p++) order.add(p);
                    order.sort(Comparator.comparingInt(p -> lot[p]));
                } else {
                    order = standing();
                }
                int table = 0;
                Integer byeP = null;
                if (order.size() % 2 == 1) {
                    for (int k = order.size() - 1; k >= 0 && byeP == null; k--) if (byes[order.get(k)] == 0) byeP = order.get(k);
                    if (byeP == null) byeP = order.get(order.size() - 1);
                    order.remove(byeP);
                }
                List<int[]> pairs = round == 1 ? adjacent(order) : pairUp(order);
                for (int[] pr : pairs) play(STAGE_SWISS, round, ++table, pr[0], pr[1], true);
                if (byeP != null) bye(STAGE_SWISS, round, ++table, byeP);
            }
            List<Integer> s = standing();
            int cut = format.cut();
            Map<Integer, Integer> seedOf = new HashMap<>();
            for (int k = 0; k < cut; k++) seedOf.put(s.get(k), k + 1);
            int[] bracket = cut == 8 ? new int[]{1, 8, 4, 5, 2, 7, 3, 6} : new int[]{1, 4, 2, 3};
            List<Integer> alive = new ArrayList<>();
            for (int sd : bracket) alive.add(s.get(sd - 1));
            List<List<Integer>> outAt = new ArrayList<>();   // 결선 판마다 진 사람
            int round = 0;
            while (alive.size() > 1) {
                round++;
                List<Integer> next = new ArrayList<>(), lost = new ArrayList<>();
                for (int k = 0; k + 1 < alive.size(); k += 2) {
                    int x = alive.get(k), y = alive.get(k + 1);
                    boolean xFirst = seedOf.get(x) < seedOf.get(y);
                    Game g = play(STAGE_FINAL, round, k / 2 + 1, xFirst ? x : y, xFirst ? y : x, false);
                    int w = g.winnerPlayer();
                    next.add(w);
                    lost.add(w == x ? y : x);
                }
                outAt.add(lost);
                alive = next;
            }
            List<Integer> ranking = new ArrayList<>();
            ranking.add(alive.get(0));
            for (int k = outAt.size() - 1; k >= 0; k--) {
                List<Integer> l = new ArrayList<>(outAt.get(k));
                l.sort(Comparator.comparingInt(s::indexOf));
                ranking.addAll(l);
            }
            for (int p : s) if (!ranking.contains(p)) ranking.add(p);
            return new Outcome(format, List.copyOf(games), ranking.stream().mapToInt(Integer::intValue).toArray(), standings(s, seedOf));
        }

        List<Standing> standings(List<Integer> s, Map<Integer, Integer> seedOf) {
            List<Standing> out = new ArrayList<>();
            for (int p = 0; p < n; p++) out.add(new Standing(p, wins[p], losses[p], byes[p], diff[p], s.indexOf(p) + 1, seedOf.getOrDefault(p, 0)));
            return out;
        }

        static List<int[]> adjacent(List<Integer> order) {
            List<int[]> out = new ArrayList<>();
            for (int k = 0; k + 1 < order.size(); k += 2) out.add(new int[]{order.get(k), order.get(k + 1)});
            return out;
        }

        /** 순위 순서대로 위에서부터, 다시 만나지 않는 짝을 끝까지 찾는다. 정 안 되면 순서대로 (다시 만남) */
        List<int[]> pairUp(List<Integer> order) {
            List<int[]> out = new ArrayList<>();
            int[] budget = {200_000};
            if (search(new ArrayList<>(order), out, budget)) return out;
            return adjacent(order);
        }

        boolean search(List<Integer> left, List<int[]> out, int[] budget) {
            if (left.isEmpty()) return true;
            if (--budget[0] < 0) return false;
            int p = left.get(0);
            for (int k = 1; k < left.size(); k++) {
                int q = left.get(k);
                if (met(p, q)) continue;
                List<Integer> rest = new ArrayList<>(left);
                rest.remove(k);
                rest.remove(0);
                out.add(new int[]{p, q});
                if (search(rest, out, budget)) return true;
                out.remove(out.size() - 1);
                if (budget[0] < 0) return false;
            }
            return false;
        }
    }

    /** 테스트 · 설명용: 한 사람이 둔 판 수 (부전승 빼고) */
    static int[] gamesPerPlayer(Outcome o, int n) {
        int[] c = new int[n];
        for (Game g : o.games()) {
            if (g.bye()) continue;
            c[g.a()]++;
            c[g.b()]++;
        }
        return c;
    }
}
