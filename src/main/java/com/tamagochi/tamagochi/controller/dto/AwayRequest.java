package com.tamagochi.tamagochi.controller.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 하루 이야기 요청. 쓰지 않는 칸은 비워도 된다 */
@Getter
@Setter
@NoArgsConstructor
public class AwayRequest {
    private String tossUserId;
    /** 개발(dev-new): true 면 응원카드를 주워 오게, false 면 못 주워 오게, 비우면 굴린다 */
    private Boolean card;
}
