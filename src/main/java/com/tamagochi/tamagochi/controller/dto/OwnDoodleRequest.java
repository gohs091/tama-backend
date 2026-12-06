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
    /** 다시 그리기 · 데려오기: 끄적이 id */
    private String id;
}
