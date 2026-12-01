package com.tamagochi.tamagochi.service.duel;

import com.tamagochi.tamagochi.domain.duel.engine.DuelEvent;
import com.tamagochi.tamagochi.domain.duel.engine.DuelMatchView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 폰에 보내는 한 판에서 상대 가방을 가린다 (받는 사람 viewer 기준). 상태가 없는 순수 함수.
 * - 상대 deck: 그 판의 턴 기록에 나온 딱지만 그대로, 나머지는 card · name · icon 을 비운다 (칸 자리 · passive 는 그대로. 칸 상태가 어차피 보여 준다)
 * - 상대 plan(작전): null
 * 턴 기록에 "나왔다" = 상대가 켠 걸음(steps), 상대 쪽 사건의 card · target(상대 자기 딱지를 가리킬 때), 내 쪽 사건이 상대 딱지를 겨눈 target(지우개 · 얼음 · 막음 · 얼림 효과).
 * armWhy 는 DuelJudge.judgeDuelBoth 가 받는 사람 기준으로 이미 고른다. 타입 · 기술 숫자 · 고유 효과는 끄적이 쪽 값이라 가리지 않는다.
 */
public final class DuelMatchMask {

    private DuelMatchMask() {}

    /** 상대 쪽 딱지를 겨누는 사건 (target 이 사건을 낸 쪽의 상대 딱지) */
    static boolean targetsOther(DuelEvent e) {
        if ("erase".equals(e.effect) || "freeze".equals(e.effect)) return true;
        return "fx".equals(e.effect) && ("sticker-seal".equals(e.fx) || "body-lock".equals(e.fx) || "ice".equals(e.status));
    }

    /** foe 쪽 딱지 가운데 턴 기록에 나온 것 */
    static Set<String> revealed(DuelMatchView.Match m, int foe) {
        Set<String> out = new HashSet<>();
        for (DuelMatchView.Turn t : m.turns()) {
            if (t.steps() != null) {
                for (DuelMatchView.Step s : t.steps()) if (s.side() == foe && s.card() != null) out.add(s.card());
            }
            if (t.events() == null) continue;
            for (DuelEvent e : t.events()) {
                if (e.side == foe) {
                    if (e.card != null) out.add(e.card);
                    if (e.target != null && !targetsOther(e)) out.add(e.target);
                } else if (e.target != null && targetsOther(e)) {
                    out.add(e.target);
                }
            }
        }
        return out;
    }

    /** 판에 끼지 않은 사람이 받는 모양: 두 쪽 가방 · 작전을 다 가린다 (턴 기록은 그대로라 어느 쪽도 그 판에서 켜진 계책만 보인다) */
    public static DuelMatchView.Match forSpectator(DuelMatchView.Match m) {
        return forViewer(forViewer(m, 0), 1);
    }

    /** viewer(0 · 1) 가 받는 모양: 상대 쪽 가방 · 작전을 가린다 */
    public static DuelMatchView.Match forViewer(DuelMatchView.Match m, int viewer) {
        int foe = 1 - viewer;
        Set<String> seen = revealed(m, foe);
        List<DuelMatchView.Side> sides = new ArrayList<>(m.sides());
        DuelMatchView.Side s = sides.get(foe);
        List<DuelMatchView.DeckCard> deck = new ArrayList<>();
        for (DuelMatchView.DeckCard c : s.deck()) {
            deck.add(seen.contains(c.card()) ? c : new DuelMatchView.DeckCard(null, null, null, c.passive(), c.opensAtTurn()));
        }
        sides.set(foe, new DuelMatchView.Side(s.name(), s.looks(), s.startLife(), s.startMemory(), s.memoryCap(), s.startType(), deck,
                null, s.grown(), s.evoHearts(), s.skills(), s.types(), s.lostPoints(), s.noZero(), s.effects()));
        return new DuelMatchView.Match(m.id(), List.copyOf(sides), m.turns(), m.result());
    }
}
