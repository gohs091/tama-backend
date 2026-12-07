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

/**
 * 하루 이야기의 한 줄 (프론트 src/duel/awayStory.ts 와 같은 식): 내가 없는 동안 끄적이가 겨룬 한 판을 끄적이 말투 한 줄로 ("버티기로 끝까지 버텼어!").
 * 화면에는 숫자도 턴도 나오지 않는다. 그 대신 한 줄의 까닭은 판정이 실제로 낸 것만 쓴다:
 * <ul>
 *   <li>계책 이름은 "그 한 장이 없었으면 그 턴을 못 이겼다"고 판정이 답한 것만 ({@link DuelJudge#judgeWithNeed} 의 need)</li>
 *   <li>나머지 까닭(필살기 막힘 · 더 키움 · 상성 · 한 대도 안 맞음)은 턴 기록에 그대로 있는 사실</li>
 * </ul>
 * 고르는 턴은 끝 정리와 같다: 뒤집은 턴 → 끝낸 턴 → 가장 크게 이긴 턴.
 * 프론트와 같은 줄을 내는지는 기대값 파일(away-stories-40.json)로 본다. 상태가 없는 순수 함수만 있다.
 */
public final class AwayStoryTeller {

    private AwayStoryTeller() {}

    /**
     * 한 줄. cause: poison 독으로 끝남 · turn 그 계책이 없었으면 못 이긴 턴 · zero 필살기를 방어로 0으로 만듦 · more 이긴 턴에 더 깎음
     * · guard 진 턴을 덜 잃고 넘김 · stage 더 키운 끄적이 · type 유리한 상성 · perfect 한 번도 안 잃음
     * · flip 뒤지다가 뒤집음 · quick 세 턴 안에 끝남 · long 열 턴 넘게 감 · close 하트 차이가 작음 · power 그 밖.
     * card: 까닭이 된 계책 id (이긴 쪽의 것. 없으면 null) · turn: 다시 보기로 틀 턴 (0부터. 맞붙어 이긴 턴이 없으면 null)
     */
    public record Story(boolean won, String cause, String card, Integer turn, String line) {}

    private static final Set<String> MORE = Set.of("shadow", "bet", "collector", "sip");
    private static final Set<String> GUARD = Set.of("hold", "border", "slide", "summon");
    /** 하트 차이가 이만큼 안쪽이면 아슬아슬 · 이 턴 안에 끝나면 금방 · 이 턴부터 오래 */
    private static final int CLOSE = 15, QUICK = 3, LONG = 10;

    /** 결정적인 턴 (프론트 duelSummary.keyMoment): turn 은 0부터 */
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

    /** 마지막 글자의 받침에 맞춰 로 · 으로 (받침이 없거나 ㄹ이면 로. 한글이 아니면 로) */
    static String ro(String w) {
        char c = w.isEmpty() ? 0 : w.charAt(w.length() - 1);
        int jong = c >= 0xAC00 && c <= 0xD7A3 ? (c - 0xAC00) % 28 : 0;
        return w + (jong == 0 || jong == 8 ? "로" : "으로");
    }

    /** 그 판에 맞는 줄을 앞선 차례로 모두 (첫 줄이 그 판의 한 줄. 하루에 같은 줄이 겹치면 다음 줄을 쓴다: {@link #day}) */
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
            // 그 턴에 켠 순서가 늦은 계책(상대를 보고 낸 것)을 먼저, 저절로 켜진 것은 그다음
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
        // 진 턴을 덜 잃고 넘긴 계책: 이긴 쪽이 판 어디에서든 썼으면 (소환은 뒤집었을 때만)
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
            // 더 키운 끄적이: 그 턴의 모습이 아니라 키운 단계를 본다 (진 쪽은 낙서로 돌아가 있어서 모습만 보면 늘 이긴 쪽이 더 자라 보인다)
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

    /** 그 판의 한 줄 */
    public static Story story(DuelJudge.Needed judged) {
        return stories(judged).get(0);
    }

    /** 하루의 판들: 판마다 한 줄씩, 같은 줄이 겹치지 않게 (그 판에 맞는 다음 줄을 쓴다. 다 겹치면 첫 줄) */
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
