package com.tamagochi.tamagochi.domain.duel.engine;

import java.util.List;

public record Fighter(String[] types, Skills[] sv, int[] lp, boolean noZero, int inkMatch, String body, String faction, String fam,
                      List<String> deck, int grown, String plan, int[] evoCost, DuelFx[] fx, String[] inkFam, String[] inkRegion,
                      List<String> slotDeck) {
    public int slotOf(String id) {
        return slotDeck == null ? deck.indexOf(id) : slotDeck.indexOf(id);
    }

    public DuelFx fxAt(int stage) {
        return fx == null ? null : fx[stage];
    }

    public String famOf(int stage) {
        return blankNull(inkFam == null ? null : inkFam[stage]);
    }

    public String regionOf(int stage) {
        return blankNull(inkRegion == null ? null : inkRegion[stage]);
    }

    Fighter masked(List<String> seenDeck, DuelFx[] seenFx) {
        return new Fighter(types, sv, lp, noZero, inkMatch, body, faction, fam, seenDeck, grown, null, evoCost, seenFx, inkFam, inkRegion, slotDeck);
    }

    private static String blankNull(String s) {
        return s == null || s.isEmpty() ? null : s;
    }
}
