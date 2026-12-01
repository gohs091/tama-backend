package com.tamagochi.tamagochi.domain.duel.engine;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 한 턴에 일어난 일 하나 (프론트 types.ts 의 DuelEvent 와 같은 JSON 모양). 화면이 기록 한 줄을 이것으로 만든다.
 * side 는 그 카드를 쓴 쪽 (poisonTick 은 독으로 잃은 쪽). 빈 칸(null)은 JSON 에 싣지 않는다.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public final class DuelEvent {
    public int side;
    public String effect;
    public String card;
    public String target;
    /** 크기 · 얻은 하트 (대박의 배수만 소수) */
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
