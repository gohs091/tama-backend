package com.tamagochi.tamagochi.controller.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 침공 요청. 쓰지 않는 칸은 비워도 된다 */
@Getter
@Setter
@NoArgsConstructor
public class InvasionRequest {
    private String tossUserId;
    /** 끝내기: 응원 시간 동안 두드린 수 */
    private Integer taps;
    /** 고르기: 가질 응원카드 id */
    private String card;
    /** 다시 시작: 스타팅 끄적이 id */
    private String starter;
    /** 배우기: 패시브 id */
    private String passive;
    /** 보상 받기: 퀘스트 id */
    private String quest;
    /** 맞서기 · 지금 침공(개발): 그날의 침공이 아니라 덤 침공 */
    private Boolean bonus;
    /** 개발: 소화한 양 · 파워를 정해 놓는다 */
    private Integer digested;
    private Integer strength;
}
