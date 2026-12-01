package com.tamagochi.tamagochi.domain.duel.engine;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 카드 칸(주머니)의 상태 (프론트 types.ts 의 DuelSlot).
 * closed · on · always · rest(restTurns턴) · spent · blocked · unusable · burned. fired 는 이번 턴에 효과를 냈다(그때만 true 로 싣는다).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record DuelSlot(String state, Integer restTurns, Boolean fired) {

    static DuelSlot of(String state) {
        return new DuelSlot(state, null, null);
    }

    DuelSlot lit() {
        return new DuelSlot(state, restTurns, true);
    }
}
