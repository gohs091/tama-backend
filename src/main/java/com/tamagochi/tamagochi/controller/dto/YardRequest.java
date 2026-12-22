package com.tamagochi.tamagochi.controller.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
public class YardRequest {
    private String tossUserId;
    private String propId;
    private String slot;
    private String background;
    private Integer x;
    private Integer y;
    private Boolean ink;
}
