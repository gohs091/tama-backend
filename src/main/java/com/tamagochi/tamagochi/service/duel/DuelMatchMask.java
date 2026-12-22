package com.tamagochi.tamagochi.service.duel;

import com.tamagochi.tamagochi.domain.duel.engine.DuelEvent;
import com.tamagochi.tamagochi.domain.duel.engine.DuelMatchView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class DuelMatchMask {

    private DuelMatchMask() {}

    static boolean targetsOther(DuelEvent e) {
        if ("erase".equals(e.effect) || "freeze".equals(e.effect)) return true;
        return "fx".equals(e.effect) && ("sticker-seal".equals(e.fx) || "body-lock".equals(e.fx) || "ice".equals(e.status));
    }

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

    public static DuelMatchView.Match forSpectator(DuelMatchView.Match m) {
        return forViewer(forViewer(m, 0), 1);
    }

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
