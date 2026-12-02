package com.tamagochi.tamagochi.domain.sticker;

/** 스티커를 처음 얻은 길 (sticker_stock.source) */
public enum StickerSource {
    /** 첫 가방 선물 봉지 */
    GIFT,
    /** 봉지를 뜯어서 (잉크 · 붉은 잉크 · 쿠폰) */
    PACK,
    /** 광장 사냥에서 그대로 떨어짐 */
    HUNT,
    /** 별가루로 바꿈 */
    DUST,
    /** 관리자가 넣음 */
    ADMIN,
    /** 퀘스트 보상 */
    QUEST
}
