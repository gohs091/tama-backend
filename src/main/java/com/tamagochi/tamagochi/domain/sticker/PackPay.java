package com.tamagochi.tamagochi.domain.sticker;

/** 봉지를 무엇으로 뜯었나 (sticker_pack_open.pay). 어느 값이든 같은 봉지, 같은 확률 표다 */
public enum PackPay {
    /** 잉크 (PointService.usePoint) */
    INK,
    /** 붉은 잉크 (PointService.useRedInk) */
    RED_INK,
    /** 봉지 쿠폰 (sticker_pack_stock.coupons) */
    COUPON,
    /** 광장 사냥에서 스티커 한 장이 그대로 떨어짐 (값 없음, 천장 세기와 상관없음) */
    HUNT,
    /** 퀘스트 보상 계책 한 장 (값 없음, 천장 세기와 상관없음. 숲 봉지 표로 한 장) */
    QUEST
}
