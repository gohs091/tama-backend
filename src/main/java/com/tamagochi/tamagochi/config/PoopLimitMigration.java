package com.tamagochi.tamagochi.config;

import com.tamagochi.tamagochi.domain.tamagotchi.VitalsRule;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.DependsOn;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 서버가 켜질 때(스케줄러가 돌기 전) 한 번: 응가 상한이 13 → 9 로 줄어든 날(2026-12-11 주인 "똥 때문에 죽는 건 줄이자")
 * 그 전 규칙으로 상한 이상 쌓인 채 살아 있던 완성작 전 끄적이를 상한 - 1 로 둔다. 배포하자마자 떠나지 않게.
 * 여러 번 돌아도 안전하다: 지금 규칙에서는 상한이 되는 그 틱에 떠나므로(dead_at), 살아 있는 완성작 전 끄적이가 상한 이상인 것은 그 전 규칙의 것뿐이다.
 * 완성작은 떠나지 않으니 건드리지 않는다 (다음에 응가가 늘 때 상한으로 맞춰진다).
 * ApplicationRunner 는 스케줄러보다 늦게 돌 수 있어 @PostConstruct 로 한다 (JPA 가 표를 만든 뒤).
 */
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
