package com.tamagochi.tamagochi.domain.sticker;

/** 봉지 쿠폰을 얻은 까닭 (sticker_pack_grant.reason) */
public enum PackGrantReason {
    /** 광장 사냥에서 떨어짐 (하루 상한을 이것으로 센다) */
    HUNT,
    /** 첫 선물 */
    GIFT,
    /** 관리자가 넣음 */
    ADMIN
}
