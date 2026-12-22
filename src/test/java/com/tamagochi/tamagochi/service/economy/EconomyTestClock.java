package com.tamagochi.tamagochi.service.economy;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

public class EconomyTestClock extends Clock {

    public static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    public volatile Instant now = Instant.parse("2026-12-02T03:00:00Z");

    @Override public ZoneId getZone() { return SEOUL; }
    @Override public Clock withZone(ZoneId zone) { return this; }
    @Override public Instant instant() { return now; }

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
