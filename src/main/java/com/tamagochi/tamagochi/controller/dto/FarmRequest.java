package com.tamagochi.tamagochi.controller.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
public class FarmRequest {
    private String tossUserId;
    private Integer plot;
    private String crop;
    private String quest;
}
