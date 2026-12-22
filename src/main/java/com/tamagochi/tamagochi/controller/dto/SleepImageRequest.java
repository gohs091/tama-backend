package com.tamagochi.tamagochi.controller.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
public class SleepImageRequest {
    private String tossUserId;
    private String imageBase64;
    private String faction;
    private String stage;
    private String idempotencyKey;
    private boolean redo;
}
