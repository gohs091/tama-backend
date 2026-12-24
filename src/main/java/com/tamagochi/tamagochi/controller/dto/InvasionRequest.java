package com.tamagochi.tamagochi.controller.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class InvasionRequest {
    private String tossUserId;
    private Integer taps;
    private java.util.List<Integer> burstAt;
    private java.util.List<Integer> tapsByAct;
    private String card;
    private String starter;
    private String pay;
    private String passive;
    private String quest;
    private Boolean bonus;
    private Boolean manual;
    private Boolean early;
    private Boolean won;
    private String run;
    private Boolean corner;
    private String requestId;
    private String skill;
    private Integer level;
    private Integer digested;
    private Integer strength;
}
