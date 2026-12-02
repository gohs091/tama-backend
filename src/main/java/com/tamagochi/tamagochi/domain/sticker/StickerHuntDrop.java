package com.tamagochi.tamagochi.domain.sticker;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 광장 사냥 한 마리의 덤: 봉지 쿠폰 한 장(coupon)과 스티커 한 장(sticker)은 따로 굴리므로 둘 다 찰 수도 있다.
 * loot 메시지에 coupon 은 cp, sticker 는 stk 로 실린다.
 */
public record StickerHuntDrop(Coupon coupon, Sticker sticker) {

    /** 쿠폰을 주웠다. count 는 주운 뒤 그 봉지의 쿠폰 수 */
    public record Coupon(String pack, int count) {}

    /**
     * 스티커가 떨어졌다. 겹친 것이면 isNew=false 이고 dust 만큼 별가루가 됐다.
     * owned · total: 주운 뒤 가진 장수 · 전체 장수 (사냥 알림 카드의 "두루마리 12 / 34", rank-collect-design.md 4.1).
     * firstTier: 이 등급을 처음 주웠다 (새 장이고, 이 등급에서 가진 것이 이 한 장뿐) → "처음 주운 SR"
     */
    public record Sticker(String id, String name, String emoji, String tier, @JsonProperty("isNew") boolean isNew, int dust, int owned, int total,
                          boolean firstTier) {}
}
