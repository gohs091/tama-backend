package com.tamagochi.tamagochi.config;

import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Component
@org.springframework.core.annotation.Order(2)
@RequiredArgsConstructor
@Slf4j
public class FreeHatchClockMigration implements ApplicationRunner {

    private final TamagotchiRepository repository;
    private final TransactionTemplate tx;
    private final Clock clock;

    @Override
    public void run(ApplicationArguments args) {
        try {
            backfill();
        } catch (Exception e) {
            log.warn("알이 된 시각 채우기 실패 (조회 · 깨우기 때 채운다): {}", e.getMessage());
        }
    }

    public int backfill() {
        LocalDateTime now = LocalDateTime.now(clock);
        long after = 0;
        int total = 0;
        while (true) {
            long cursor = after;
            List<Tamagotchi> rows = tx.execute(s -> {
                List<Tamagotchi> page = repository.findTop500ByEvolutionStageAndEggSinceIsNullAndIdGreaterThanOrderByIdAsc(EvolutionStage.EGG, cursor);
                repository.saveAll(page.stream().filter(t -> t.markLegacyEggIfMissing(now)).toList());
                return page;
            });
            if (rows == null || rows.isEmpty()) break;
            total += rows.size();
            after = rows.get(rows.size() - 1).getId();
        }
        if (total > 0) log.info("배포 전부터 알이던 끄적이 {}마리: 이미 기다린 것으로 채움 (한 번 무료)", total);
        return total;
    }
}
