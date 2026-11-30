package com.tamagochi.tamagochi.controller.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/** 듀얼 API 요청: 가방 저장(PUT /api/duel/bag)과 결과 남기기(POST /api/duel/result). 쓰지 않는 칸은 비워도 된다 */
@Getter
@Setter
@NoArgsConstructor
public class DuelRequest {

    private String tossUserId;
    /** 화면이 본 끄적이 (가방 저장: 지금 끄적이가 아니면 거절) */
    private String petId;
    /** 주머니 다섯 (빈 칸 null) */
    private List<String> pockets;
    /** 작전 프리셋 id */
    private String plan;

    // ── 결과 남기기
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
