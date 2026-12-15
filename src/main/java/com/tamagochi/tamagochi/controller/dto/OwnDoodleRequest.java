package com.tamagochi.tamagochi.controller.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 나만의 끄적이 요청. 쓰지 않는 칸은 비워도 된다 */
@Getter
@Setter
@NoArgsConstructor
public class OwnDoodleRequest {
    private String tossUserId;
    /** 사기: 밑그림 (base64 또는 data URL) */
    private String sketch;
    /** 사기: 앱이 만든 요청 id (같은 요청이 다시 와도 값을 한 번만 받는다) */
    private String requestId;
    /** 사기: 진영 (낙서 · 스케치의 색에 쓰인다. 없어도 된다) */
    private String faction;
    /** 사기: 그린 사람이 확인 · 고친 이름 (읽어 보기의 답을 보고 정한 것. 없어도 된다) */
    private String kind;
    /** 알 맡기기: 어디서 온 알인가 (없음 · "draw" 그렸다 / "photo" 사진을 골랐다) */
    private String source;
    /** 다시 그리기 · 데려오기: 끄적이 id */
    private String id;
    /** 데려오기: 지금 키우는 끄적이와 헤어지고 바로 데려온다 (알이 아니어도 된다) */
    private Boolean replace;
    /** 알 맡기기: 화면에 보일 밑그림 (도트 png data URL). sketch 는 서버에 보낼 jpeg data URL */
    private String show;
    /** 알 깨우기: morning(그린 다음 날 아침부터) · ad(광고를 보고 바로) · ios(광고 없이 바로) */
    private String via;
}
