package com.tamagochi.tamagochi.domain.sticker;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 광장 사냥 한 마리의 덤: 봉지 쿠폰 한 장(coupon)과 스티커 한 장(sticker)은 따로 굴리므로 둘 다 찰 수도 있다.
 * loot 메시지에 coupon 은 cp, sticker 는 stk 로 실린다.
 */
public record StickerHuntDrop(Coupon coupon, Sticker sticker) {

    /** 쿠폰을 주웠다. count 는 주운 뒤 그 봉지의 쿠폰 수 */
    public record Coupon(String pack, int count) {}

    /** 스티커가 떨어졌다. 겹친 것이면 isNew=false 이고 dust 만큼 별가루가 됐다 */
    public record Sticker(String id, String name, String emoji, String tier, @JsonProperty("isNew") boolean isNew, int dust) {}
}
