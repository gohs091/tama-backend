package com.tamagochi.tamagochi.controller.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;

/** 잉크 주머니 정산 (POST /api/point/pouch/settle) */
@Getter
@NoArgsConstructor
public class PouchSettleRequest {
    private String tossUserId;
    /** true 면 광고를 보고 받는다 (주머니의 3배). 광고 보상 한 번으로 센다 */
    private Boolean withAd;
    /** 앱이 누를 때마다 새로 만드는 값. 같은 값이 다시 오면 한 번만 받는다 */
    private String requestId;
    /** 앱이 잰 광고 시청 시간(ms). 모르면 null. withAd 일 때만 본다 */
    private Long watchMs;
}
