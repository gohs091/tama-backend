package com.tamagochi.tamagochi.controller.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
public class ExchangeInkRequest {
    private String tossUserId;
    private String packId;
    private String requestId;
}
