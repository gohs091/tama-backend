package com.tamagochi.tamagochi.controller.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class OwnDoodleRequest {
    private String tossUserId;
    private String sketch;
    private String requestId;
    private String faction;
    private String kind;
    private String source;
    private String id;
    private Boolean replace;
    private String show;
    private String via;
}
