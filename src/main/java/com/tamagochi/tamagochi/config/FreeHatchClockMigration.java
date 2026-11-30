package com.tamagochi.tamagochi.config;

import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.usage.PetEvent;
import com.tamagochi.tamagochi.domain.usage.PetEventType;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.repository.usage.PetEventRepository;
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
 * 서버가 켜질 때 한 번: 알이 된 시각(egg_since)이 없는 예전 알에 시각을 채운다. 여러 번 돌아도 안전하다 (빈 것만 채운다).
 * 알이 된 뒤 24시간이 지나면 붉은 잉크 없이 깨우는데, 이 열이 생기기 전의 알은 언제 알이 됐는지 적혀 있지 않다.
 * - 한 번도 깨운 적 없는 첫 알: 어차피 무료다. 만든 시각(created_at)을 적는다.
 * - 그다음 알: 이 사람의 마지막 끄적이 사건(pet_event)이 다시 시작 · 다시 그리기면 그 시각이 알이 된 때다
 *   (알이 되는 길은 처음 만들기 · 다시 시작 · 다시 그리기뿐이고, 깨우면 HATCH 가 남는다).
 *   그렇지 않으면(사건 기록이 생기기 전에 알이 됐거나 기록이 빠졌다) 알 수 없으니 지금부터 잰다:
 *   지금처럼 붉은 잉크로는 바로 깨울 수 있고, 24시간 뒤에는 무료가 된다. 시각을 지어내 바로 무료로 만들지는 않는다.
 */
@Component
@org.springframework.core.annotation.Order(2)
@RequiredArgsConstructor
@Slf4j
public class FreeHatchClockMigration implements ApplicationRunner {

    private final TamagotchiRepository repository;
    private final PetEventRepository petEvents;
    private final TransactionTemplate tx;
    private final Clock clock;

    @Override
    public void run(ApplicationArguments args) {
        try {
            backfill();
        } catch (Exception e) {
            // 채우지 못한 알은 상태를 조회하거나 깨울 때 그때부터 잰다 (TamagotchiService). 서버는 그대로 뜬다
            log.warn("알이 된 시각 채우기 실패: {}", e.getMessage());
        }
    }

    void backfill() {
        LocalDateTime now = LocalDateTime.now(clock);
        long after = 0;
        int fromEvent = 0, fromNow = 0, firstEgg = 0;
        while (true) {
            long cursor = after;
            List<Tamagotchi> rows = tx.execute(s -> {
                List<Tamagotchi> page = repository.findTop500ByEvolutionStageAndEggSinceIsNullAndIdGreaterThanOrderByIdAsc(EvolutionStage.EGG, cursor);
                repository.saveAll(page.stream().filter(t -> t.markEggSinceIfMissing(eggSince(t, now))).toList());
                return page;
            });
            if (rows == null || rows.isEmpty()) break;
            for (Tamagotchi t : rows) {
                if (t.hatchFree()) firstEgg++;
                else if (now.equals(t.getEggSince())) fromNow++;
                else fromEvent++;
            }
            after = rows.get(rows.size() - 1).getId();
        }
        if (firstEgg + fromEvent + fromNow > 0) {
            log.info("알이 된 시각 채움: 첫 알 {} · 사건 기록으로 {} · 지금부터 {}", firstEgg, fromEvent, fromNow);
        }
    }

    /** 이 알이 알이 된 때로 볼 시각 */
    public LocalDateTime eggSince(Tamagotchi t, LocalDateTime now) {
        if (t.hatchFree()) return t.getCreatedAt() == null ? now : t.getCreatedAt();
        PetEvent last = petEvents.findFirstByUserIdOrderByIdDesc(t.getUser().getId()).orElse(null);
        if (last == null || last.getCreatedAt() == null || last.getCreatedAt().isAfter(now)) return now;
        boolean becameEgg = PetEventType.RESTART.name().equals(last.getType()) || PetEventType.REDRAW.name().equals(last.getType());
        return becameEgg ? last.getCreatedAt() : now;
    }
}
