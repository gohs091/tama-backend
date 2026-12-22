package com.tamagochi.tamagochi.controller.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
public class EvolveImageRequest {
    private String tossUserId;
    private String imageUrl;
    private String imageBase64;
    private String referenceImageBase64;
    private String faction;
    private String stage;
    private Integer designIndex;
}
