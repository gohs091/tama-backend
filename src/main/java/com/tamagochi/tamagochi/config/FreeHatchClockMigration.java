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

/**
 * 서버가 켜질 때 한 번: 알이 된 시각(egg_since)이 없는 알에 시각을 채운다. 여러 번 돌아도 안전하다 (빈 것만 채운다).
 * 알이 된 뒤 24시간이 지나면 붉은 잉크 없이 깨우는데, 이 열이 생기기 전(배포 전)부터 알이던 끄적이는 시각이 없다.
 * 주인 결정(2026-11-30): "이미 알인 애들은 그냥 한 번 새로 그리게 해 줘" — 사건 기록이나 배포 시각을 보지 않고
 * 모두 이미 기다린 것으로 채운다 ({@link Tamagotchi#markLegacyEggIfMissing}): 바로 한 번 무료로 깨운다.
 * 깨우면 조건이 끝나고, 다시 알이 되면 그때부터 다시 24시간이다.
 * 여기서 못 채운 알은 상태 조회 · 깨우기 때 같은 뜻으로 채운다 (TamagotchiService).
 */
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
