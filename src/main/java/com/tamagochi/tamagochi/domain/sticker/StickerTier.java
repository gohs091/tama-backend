package com.tamagochi.tamagochi.domain.sticker;

/**
 * 스티커 등급 (설계 3판 1.1절). 화면 이름과 그림은 봉지 표(sticker-packs.json 의 tiers)에 있다.
 * 등급은 세기가 아니라 별남이다. 첫 선물 다섯 장도 BASIC 이지만 봉지에는 없다.
 */
public enum StickerTier {
    BASIC, STAR, SHINY, RAINBOW
}
