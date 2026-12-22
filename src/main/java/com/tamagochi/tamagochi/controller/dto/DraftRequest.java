package com.tamagochi.tamagochi.controller.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class DraftRequest {

    private String tossUserId;
    private Long runId;
    private Integer n;
    private String card;
    private Long gameId;
    private Integer k;
    private String move;
    private String requestId;
}
