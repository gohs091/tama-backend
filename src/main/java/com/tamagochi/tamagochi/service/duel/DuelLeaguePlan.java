package com.tamagochi.tamagochi.service.duel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

public final class DuelLeaguePlan {

    private DuelLeaguePlan() {}

    public static final String FINAL_ONLY = "FINAL_ONLY", ROUND_ROBIN = "ROUND_ROBIN", SWISS = "SWISS";
    public static final String STAGE_SWISS = "SWISS", STAGE_LEAGUE = "LEAGUE", STAGE_FINAL = "FINAL";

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

    public record Result(int winner, int lifeA, int lifeB, Object payload) {}

    public interface Judge {
        Result play(int a, int b, int seed);
    }

    public record Game(String stage, int round, int table, int a, int b, int seed, Result result) {
        public boolean bye() { return b < 0; }
        public int winnerPlayer() { return bye() ? a : (result.winner() == 0 ? a : b); }
        public int[] shownLife() { return bye() ? null : new int[]{Math.max(0, result.lifeA()), Math.max(0, result.lifeB())}; }
    }

    public record Standing(int player, int wins, int losses, int byes, int diff, int swissRank, int seed) {}

    public record Outcome(Format format, List<Game> games, int[] ranking, List<Standing> standings) {
        public int rankOf(int player) {
            for (int k = 0; k < ranking.length; k++) if (ranking[k] == player) return k + 1;
            return 0;
        }
    }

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

    private static final class Run {
        final int n;
        final long seed;
        final Judge judge;
        final Format format;
        final int[] lot;
        final int[] wins, losses, byes, diff;
        final Map<Long, Integer> met = new HashMap<>();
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

        List<Integer> standing() {
            List<Integer> out = new ArrayList<>();
            for (int p = 0; p < n; p++) out.add(p);
            out.sort(Comparator.<Integer>comparingInt(p -> -wins[p]).thenComparingInt(p -> -diff[p]).thenComparingInt(p -> lot[p]));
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
                order.add(1, order.remove(m - 1));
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
            List<List<Integer>> outAt = new ArrayList<>();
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
