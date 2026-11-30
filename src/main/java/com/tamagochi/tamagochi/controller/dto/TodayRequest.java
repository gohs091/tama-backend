package com.tamagochi.tamagochi.controller.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;

/** 오늘의 할 일 요청 (도장 찍기 · 퀘스트 잉크 받기). 날짜 · 횟수는 받지 않는다 (서버가 센다) */
@Getter
@NoArgsConstructor
public class TodayRequest {
    private String tossUserId;
}
