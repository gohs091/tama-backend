package com.tamagochi.tamagochi.controller.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
public class PouchSettleRequest {
    private String tossUserId;
    private Boolean withAd;
    private String requestId;
    private Long watchMs;
}
