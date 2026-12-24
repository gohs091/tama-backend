package com.tamagochi.tamagochi.controller.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@NoArgsConstructor
public class DuelRequest {

    private String tossUserId;
    private String petId;
    private List<String> pockets;
    private String plan;

    private String mode;
    private Integer round;
    private Foe foe;
    private Boolean won;
    private Integer turns;
    private Integer lifeMe;
    private Integer lifeFoe;
    private String rule;

    @Getter
    @Setter
    @NoArgsConstructor
    public static class Foe {
        private String kind;
        private String key;
        private Integer grown;
    }
}
