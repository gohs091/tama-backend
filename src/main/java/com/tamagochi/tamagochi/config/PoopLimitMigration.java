package com.tamagochi.tamagochi.config;

import com.tamagochi.tamagochi.domain.tamagotchi.VitalsRule;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.DependsOn;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@DependsOn("entityManagerFactory")
@RequiredArgsConstructor
@Slf4j
public class PoopLimitMigration {

    private final JdbcTemplate jdbc;
    private final VitalsRule rule;

    @PostConstruct
    public void run() {
        try {
            int n = clamp();
            if (n > 0) log.info("응가 상한이 줄어 {}마리의 응가를 {}개로 맞춤 (바로 떠나지 않게)", n, rule.maxPoop() - 1);
        } catch (Exception e) {
            log.warn("응가 상한 맞추기 실패: {}", e.getMessage());
        }
    }

    int clamp() {
        return jdbc.update("UPDATE tamagotchi SET poop_count = ? WHERE dead_at IS NULL AND evolution_stage <> 'ADULT' AND poop_count >= ?",
                rule.maxPoop() - 1, rule.maxPoop());
    }
}
