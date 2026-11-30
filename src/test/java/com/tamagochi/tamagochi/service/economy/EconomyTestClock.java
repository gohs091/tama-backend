package com.tamagochi.tamagochi.service.economy;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

/** 잉크 벌이 테스트의 시계: 한국 날짜를 마음대로 옮긴다 (@Import(EconomyTestClock.Config.class)) */
public class EconomyTestClock extends Clock {

    public static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    /** 2026-12-02(수) 12:00 KST */
    public volatile Instant now = Instant.parse("2026-12-02T03:00:00Z");

    @Override public ZoneId getZone() { return SEOUL; }
    @Override public Clock withZone(ZoneId zone) { return this; }
    @Override public Instant instant() { return now; }

    /** 한국 시각으로 맞춘다. 예: "2026-12-02T23:59:00" */
    public void setKst(String localDateTime) {
        now = java.time.LocalDateTime.parse(localDateTime).atZone(SEOUL).toInstant();
    }

    public void plusDays(long days) {
        now = now.plusSeconds(days * 86_400);
    }

    public void plusSeconds(long seconds) {
        now = now.plusSeconds(seconds);
    }

    @TestConfiguration
    public static class Config {
        @Bean
        @Primary
        public EconomyTestClock economyTestClock() {
            return new EconomyTestClock();
        }
    }
}
