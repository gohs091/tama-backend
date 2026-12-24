package com.tamagochi.tamagochi.controller.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
public class TrainingStartRequest {
    private String tossUserId;
    private String rematchSessionId;
    private boolean hero;
}
