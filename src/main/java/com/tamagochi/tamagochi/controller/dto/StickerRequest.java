package com.tamagochi.tamagochi.controller.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
public class StickerRequest {
    private String tossUserId;
    private String pack;
    private String sticker;
    private String requestId;
    private String pay;
    private Integer count;
    private String type;
    private String detail;
}
