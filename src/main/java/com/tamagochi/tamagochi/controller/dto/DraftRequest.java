package com.tamagochi.tamagochi.controller.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 오늘의 드래프트 요청 (draft-api-note.md). 쓰지 않는 칸은 비워도 된다 */
@Getter
@Setter
@NoArgsConstructor
public class DraftRequest {

    private String tossUserId;
    private Long runId;
    /** 고르기 칸 (0부터) */
    private Integer n;
    /** 고른 계책 id */
    private String card;
    private Long gameId;
    /** 이 판에서 내 몇 번째 수 (0부터) */
    private Integer k;
    /** 계책 id | PASS | EVOLVE | STAY */
    private String move;
    /** 보상 받기 요청 번호 (앱이 만든 글자) */
    private String requestId;
}
