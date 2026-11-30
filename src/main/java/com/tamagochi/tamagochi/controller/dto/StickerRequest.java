package com.tamagochi.tamagochi.controller.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 스티커 요청. pack = 봉지 id(뜯기), sticker = 스티커 id(바꾸기), requestId = 앱이 만든 고유값(같으면 같은 결과, 40자까지),
 * pay = INK · RED_INK · COUPON (뜯기), count = 한 번에 뜯는 봉지 수(표의 multi 가운데 하나, 비우면 1)
 */
@Getter
@NoArgsConstructor
public class StickerRequest {
    private String tossUserId;
    private String pack;
    private String sticker;
    private String requestId;
    private String pay;
    private Integer count;
    /** 화면 사건 (POST /api/stickers/events): SHOP_OPEN · ODDS_VIEW · BUY_CANCEL · ALBUM_OPEN · OPEN_SHOW */
    private String type;
    /** 화면 사건의 갈래 (ODDS_VIEW: TIERS · CARDS · CONTENTS, BUY_CANCEL: INK · RED_INK · COUPON, OPEN_SHOW: SKIP · FULL) */
    private String detail;
}
