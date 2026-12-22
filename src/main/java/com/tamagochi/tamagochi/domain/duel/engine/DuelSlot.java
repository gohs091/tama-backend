package com.tamagochi.tamagochi.domain.duel.engine;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record DuelSlot(String state, Integer restTurns, Boolean fired) {

    static DuelSlot of(String state) {
        return new DuelSlot(state, null, null);
    }

    DuelSlot lit() {
        return new DuelSlot(state, restTurns, true);
    }
}
