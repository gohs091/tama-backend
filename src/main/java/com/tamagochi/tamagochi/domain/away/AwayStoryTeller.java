package com.tamagochi.tamagochi.domain.away;

import com.tamagochi.tamagochi.domain.duel.engine.DuelCore;
import com.tamagochi.tamagochi.domain.duel.engine.DuelEvent;
import com.tamagochi.tamagochi.domain.duel.engine.DuelJudge;
import com.tamagochi.tamagochi.domain.duel.engine.DuelMatchView;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class AwayStoryTeller {

    private AwayStoryTeller() {}

    public record Story(boolean won, String cause, String card, Integer turn, String line) {}

    private static final Set<String> MORE = Set.of("shadow", "bet", "collector", "sip");
    private static final Set<String> GUARD = Set.of("hold", "border", "slide", "summon");
    private static final int CLOSE = 15, QUICK = 3, LONG = 10;

    record Key(int turn, String kind) {}

    static Key keyMoment(DuelMatchView.Match m) {
        int W = m.result().winner(), L = 1 - W;
        List<DuelMatchView.Turn> turns = m.turns();
        if (turns.isEmpty()) return null;
        for (int k = turns.size() - 1; k >= 0; k--) {
            if (!isWinner(turns.get(k), W)) continue;
            if (lifeAt(m, k - 1, W) < lifeAt(m, k - 1, L) && lifeAt(m, k, W) > lifeAt(m, k, L)) return new Key(k, "flip");
        }
        int last = turns.size() - 1;
        if (isWinner(turns.get(last), W) && turns.get(last).lost() > 0) return new Key(last, "finish");
        int best = -1;
        for (int k = 0; k < turns.size(); k++) {
            DuelMatchView.Turn t = turns.get(k);
            if (isWinner(t, W) && t.lost() > 0 && (best < 0 || t.lost() > turns.get(best).lost())) best = k;
        }
        return best >= 0 ? new Key(best, "big") : null;
    }

    private static boolean isWinner(DuelMatchView.Turn t, int side) {
        return t.winner() != null && t.winner() == side;
    }

    private static int lifeAt(DuelMatchView.Match m, int k, int side) {
        return k < 0 ? m.sides().get(side).startLife() : Math.max(0, m.turns().get(k).sides().get(side).life());
    }

    static String ro(String w) {
        char c = w.isEmpty() ? 0 : w.charAt(w.length() - 1);
        int jong = c >= 0xAC00 && c <= 0xD7A3 ? (c - 0xAC00) % 28 : 0;
        return w + (jong == 0 || jong == 8 ? "로" : "으로");
    }

    public static List<Story> stories(DuelJudge.Needed judged) {
        DuelMatchView.Match m = judged.match();
        int W = m.result().winner(), L = 1 - W;
        boolean won = W == 0;
        List<Story> out = new ArrayList<>();
        List<DuelMatchView.Turn> turns = m.turns();
        int[] life = m.result().life();

        DuelMatchView.Turn last = turns.isEmpty() ? null : turns.get(turns.size() - 1);
        if (last != null && last.winner() == null && life[L] <= 0 && last.sides().get(L).startLoss() > 0) {
            out.add(new Story(won, "poison", "poison", null, won ? "독으로 끝냈어!" : "독에 당했어…"));
            return out;
        }

        Key key = keyMoment(m);
        Integer k = key == null ? null : key.turn();
        DuelMatchView.Turn t = k == null ? null : turns.get(k);
        if (t != null) {
            List<String> armed = new ArrayList<>();
            if (t.steps() != null) for (DuelMatchView.Step s : t.steps()) if (s.side() == W && s.card() != null) armed.add(s.card());
            List<String> need = new ArrayList<>(k < judged.need().size() ? judged.need().get(k) : List.of());
            need.sort(Comparator.comparingInt((String c) -> armed.lastIndexOf(c)).reversed());
            if (!need.isEmpty()) {
                String id = need.get(0), name = name(m, W, id), c = ro(name);
                String win = "flip".equals(key.kind()) ? c + " 뒤집었어!" : "finish".equals(key.kind()) ? c + " 끝냈어!" : c + " 크게 이겼어!";
                String lose = "flip".equals(key.kind()) ? name + "에 뒤집혔어…" : name + "에 당했어…";
                out.add(new Story(won, "turn", id, k, won ? win : lose));
            }
            if (Boolean.TRUE.equals(t.sides().get(L).zeroed())) out.add(new Story(won, "zero", null, k, won ? "필살기를 딱 막았어!" : "필살기가 막혔어…"));
            for (DuelEvent e : t.events()) {
                if (e.side == W && MORE.contains(e.effect) && e.card != null && !e.card.isEmpty()) {
                    String name = name(m, W, e.card);
                    out.add(new Story(won, "more", e.card, k, won ? ro(name) + " 크게 이겼어!" : name + "에 크게 당했어…"));
                    break;
                }
            }
        }
        guard:
        for (int j = 0; j < turns.size(); j++) {
            for (DuelEvent e : turns.get(j).events()) {
                if (e.side == W && GUARD.contains(e.effect) && e.card != null && !e.card.isEmpty() && (!"summon".equals(e.effect) || Boolean.TRUE.equals(e.flipped))) {
                    String c = ro(name(m, W, e.card));
                    out.add(new Story(won, "guard", e.card, j, won ? c + " 끝까지 버텼어!" : c + " 버티더라…"));
                    break guard;
                }
            }
        }
        if (t != null) {
            DuelMatchView.TurnSide tw = t.sides().get(W), tl = t.sides().get(L);
            if (m.sides().get(W).grown() > m.sides().get(L).grown() && tw.stage() > tl.stage()) {
                out.add(new Story(won, "stage", null, k, won ? "내가 더 자라서 이겼어!" : "나보다 커서 졌어…"));
            }
            if (DuelCore.beats(tw.type(), tl.type())) out.add(new Story(won, "type", null, k, won ? "상성이 딱 맞았어!" : "상성이 안 맞았어…"));
        }
        if (life[W] >= m.sides().get(W).startLife()) out.add(new Story(won, "perfect", null, k, won ? "한 대도 안 맞았어!" : "한 대도 못 때렸어…"));
        if (key != null && "flip".equals(key.kind())) out.add(new Story(won, "flip", null, k, won ? "지다가 뒤집었어!" : "이기다가 뒤집혔어…"));
        if (m.result().turns() <= QUICK) out.add(new Story(won, "quick", null, k, won ? "눈 깜짝할 새 이겼어!" : "눈 깜짝할 새 졌어…"));
        if (m.result().turns() >= LONG) out.add(new Story(won, "long", null, k, won ? "오래 버텨서 이겼어!" : "오래 버텼는데 졌어…"));
        if (m.result().tieBreak() || life[W] - Math.max(0, life[L]) <= CLOSE) out.add(new Story(won, "close", null, k, won ? "아슬아슬하게 이겼어!" : "아깝게 졌어…"));
        out.add(new Story(won, "power", null, k, won ? "힘으로 이겼어!" : "힘이 모자랐어…"));
        return out;
    }

    private static String name(DuelMatchView.Match m, int side, String card) {
        for (DuelMatchView.DeckCard d : m.sides().get(side).deck()) if (d.card().equals(card)) return d.name();
        return card;
    }

    public static Story story(DuelJudge.Needed judged) {
        return stories(judged).get(0);
    }

    public static List<Story> day(List<DuelJudge.Needed> matches) {
        Set<String> used = new HashSet<>();
        List<Story> out = new ArrayList<>();
        for (DuelJudge.Needed m : matches) {
            List<Story> all = stories(m);
            Story s = all.stream().filter(x -> !used.contains(x.line())).findFirst().orElse(all.get(0));
            used.add(s.line());
            out.add(s);
        }
        return out;
    }
}
