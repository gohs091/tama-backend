package com.tamagochi.tamagochi.controller.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
public class TowerRequest {
    private String tossUserId;
    private Integer floor;
    private Integer map;
    private String runId;
}
