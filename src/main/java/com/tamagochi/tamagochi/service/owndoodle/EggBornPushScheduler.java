package com.tamagochi.tamagochi.service.owndoodle;

import com.tamagochi.tamagochi.domain.owndoodle.OwnDoodle;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.repository.owndoodle.OwnDoodleRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.push.PushService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

@Slf4j
@Component
@RequiredArgsConstructor
public class EggBornPushScheduler {

    static final String KIND = "egg-born";
    static final int WITHIN_HOURS = 48;
    static final int KIND_MAX = 12;
    static final String NO_KIND = "내가 그린";

    private final OwnDoodleRepository doodles;
    private final TamagotchiRepository pets;
    private final PushService push;
    private final Clock clock;

    @Scheduled(fixedDelay = 300_000, initialDelay = 200_000)
    @Transactional
    public void tick() {
        if (!push.eventOn(KIND)) return;
        tick(LocalDateTime.now(clock));
    }

    int tick(LocalDateTime now) {
        int sent = 0;
        for (OwnDoodle d : doodles.findByCreatedAtAfterAndBabyKeyIsNotNull(now.minusHours(WITHIN_HOURS))) {
            try {
                Tamagotchi pet = pets.findActiveByUserId(d.getUserId()).orElse(null);
                if (pet == null || pet.isDead() || pets.existsByOwnDoodleId(d.getPublicId())) continue;
                if (push.sendEvent(pet, KIND, d.getPublicId() + ":" + now.toLocalDate(), 1, now, nameOf(d.getKind()))) sent++;
            } catch (Exception e) {
                log.warn("알 알림: 처리 실패 - user={}: {}", d.getUserId(), e.getMessage());
            }
        }
        if (sent > 0) log.info("알 알림: {}건 보냄", sent);
        return sent;
    }

    static String nameOf(String kind) {
        String k = kind == null ? "" : kind.trim();
        return k.isEmpty() || k.length() > KIND_MAX || k.contains("\n") ? NO_KIND : k;
    }
}
