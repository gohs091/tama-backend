package com.tamagochi.tamagochi.domain.duel.engine;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public final class DuelEvent {
    public int side;
    public String effect;
    public String card;
    public String target;
    public Number amount;
    public Boolean flipped;
    public String type;
    public Integer stage;
    public Boolean again;
    @com.fasterxml.jackson.annotation.JsonProperty("short")
    public Boolean isShort;
    public Boolean down;
    public Boolean zero;
    public String fx;
    public String status;
    public String how;

    DuelEvent(int side, String effect) {
        this.side = side == 0 ? 0 : 1;
        this.effect = effect;
    }

    DuelEvent card(String v) { card = v; return this; }
    DuelEvent target(String v) { target = v; return this; }
    DuelEvent amount(Number v) { amount = v; return this; }
    DuelEvent flipped(boolean v) { flipped = v; return this; }
    DuelEvent type(String v) { type = v; return this; }
    DuelEvent fx(String v) { fx = v; return this; }
    DuelEvent status(String v) { status = v; return this; }
    DuelEvent how(String v) { how = v; return this; }
}
