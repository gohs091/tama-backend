package com.tamagochi.tamagochi.service.lunch;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class LegacyLunchMigration {

    private final LunchService lunchService;

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        try {
            int migrated = lunchService.migrateLegacyPantries();
            if (migrated > 0) log.info("예전 도시락을 지금 도시락으로 바꿨어요: 찬장 {}개", migrated);
        } catch (RuntimeException e) {
            log.warn("예전 도시락 일괄 변환을 건너뛰어요 (읽을 때 다시 바꿔요)", e);
        }
    }
}
