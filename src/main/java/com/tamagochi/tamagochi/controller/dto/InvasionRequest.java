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
    /** 끝내기: 내 카드가 터진 때 (응원 시간이 시작된 뒤의 ms, 터진 차례대로) */
    private java.util.List<Integer> burstAt;
    /** 끝내기 (세 합으로 나눈 판): 합마다 두드린 수. 있으면 이것으로 결과를 정한다 (예전 앱은 보내지 않는다) */
    private java.util.List<Integer> tapsByAct;
    /** 고르기: 가질 응원카드 id */
    private String card;
    /** 다시 시작: 스타팅 끄적이 id */
    private String starter;
    /** 되사 오기: 무엇으로 값을 내나 (red 붉은 잉크 · black 검은 잉크) */
    private String pay;
    /** 배우기: 패시브 id */
    private String passive;
    /** 보상 받기: 퀘스트 id */
    private String quest;
    /** 맞서기 · 지금 침공(개발): 그날의 침공이 아니라 덤 침공 */
    private Boolean bonus;
    /** 맞서기: 기술 싸움으로 맞선다 (앱이 차례마다 고른다: 끝내지 않은 판을 더 오래 기다려 준다) */
    private Boolean manual;
    /** 맞서기: 먼저 맞서기 (침공 시각을 기다리지 않고 다음 악당을 지금 부른다. 기술 싸움만) */
    private Boolean early;
    /** 기술 싸움 끝 (night): 이겼나 */
    private Boolean won;
    /** 기술 싸움의 판 (night · reward · run): 앱의 Run 을 JSON 글로 */
    private String run;
    /** 개발: 소화한 양 · 파워를 정해 놓는다 */
    private Integer digested;
    private Integer strength;
}
