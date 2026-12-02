package com.tamagochi.tamagochi.domain.duel.engine;

import java.util.List;

/**
 * 판정 안에서 쓰는 한쪽의 값: 비어 있던 값을 채운 것 (프론트 Fighter). 바꾸지 않는다.
 * plan 이 null 이면 모르는 작전(두뇌가 보는 상대), fx · inkFam · inkRegion 이 null 이면 없음.
 */
public record Fighter(String[] types, Skills[] sv, int[] lp, boolean noZero, int inkMatch, String body, String faction, String fam,
                      List<String> deck, int grown, String plan, int[] evoCost, DuelFx[] fx, String[] inkFam, String[] inkRegion,
                      List<String> slotDeck) {

    /** 가방의 몇 번째 칸인가 (0부터, 없으면 -1). 가린 상대도 드러난 계책의 칸은 안다 */
    public int slotOf(String id) {
        return slotDeck == null ? deck.indexOf(id) : slotDeck.indexOf(id);
    }

    /** 그 모습의 효과 (없으면 null) */
    public DuelFx fxAt(int stage) {
        return fx == null ? null : fx[stage];
    }

    /** 그 모습에 바른 잉크의 계열 (낙서 · 빈 글은 null) */
    public String famOf(int stage) {
        return blankNull(inkFam == null ? null : inkFam[stage]);
    }

    /** 그 모습에 바른 잉크의 집 구역 */
    public String regionOf(int stage) {
        return blankNull(inkRegion == null ? null : inkRegion[stage]);
    }

    /** 두뇌에게 보여 주는 상대: 드러난 스티커만 · 드러난 효과만 · 작전은 모른다 */
    Fighter masked(List<String> seenDeck, DuelFx[] seenFx) {
        return new Fighter(types, sv, lp, noZero, inkMatch, body, faction, fam, seenDeck, grown, null, evoCost, seenFx, inkFam, inkRegion, slotDeck);
    }

    private static String blankNull(String s) {
        return s == null || s.isEmpty() ? null : s;
    }
}
