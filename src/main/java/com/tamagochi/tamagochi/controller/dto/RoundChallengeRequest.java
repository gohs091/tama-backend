package com.tamagochi.tamagochi.controller.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class RoundChallengeRequest {
    private String tossUserId;
    private String runId;
    private Integer rounds;
    private Boolean clear;
    private Long watchMs;
}
