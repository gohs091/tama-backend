package com.tamagochi.tamagochi.controller.dto;

import com.tamagochi.tamagochi.service.retouch.RetouchService;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.List;

/** 그림 보강하기 저장 · 되돌리기. changes 는 처음 그림 기준 바뀐 칸 전체 목록 (되돌리기는 쓰지 않는다) */
@Getter
@NoArgsConstructor
public class RetouchRequest {
    private String tossUserId;
    /** baby | child | adult */
    private String stage;
    private List<RetouchService.Change> changes;
}
