package com.tamagochi.tamagochi.service.invasion;

import com.tamagochi.tamagochi.domain.invasion.InvasionRules;
import com.tamagochi.tamagochi.domain.invasion.InvasionState;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.repository.invasion.InvasionStateRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.push.PushService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tamagotchi.invasion.enabled", havingValue = "true")
public class InvasionPushScheduler {

    static final String KIND = "invasion";
    static final int DAILY_MAX = 2;

    private final InvasionStateRepository states;
    private final TamagotchiRepository pets;
    private final PushService push;
    private final InvasionRules rules;
    private final Clock clock;

    @Scheduled(fixedDelay = 60_000, initialDelay = 150_000)
    @Transactional
    public void tick() {
        tick(LocalDateTime.now(clock));
    }

    int tick(LocalDateTime now) {
        int sent = 0;
        for (InvasionState s : states.findSoon(now, now.plusSeconds(rules.soonSeconds()))) {
            try {
                Tamagotchi pet = pets.findActiveByUserId(s.getUserId()).orElse(null);
                if (pet == null || !pet.isReadyMade() || pet.isDead() || pet.getEvolutionStage() == EvolutionStage.EGG || !pet.getPublicId().equals(s.getPetPublicId())) continue;
                if (push.sendEvent(pet, KIND, s.getNextAt().toString(), DAILY_MAX, now)) sent++;
            } catch (Exception e) {
                log.warn("침공 알람: 처리 실패 - user={}: {}", s.getUserId(), e.getMessage());
            }
        }
        if (sent > 0) log.info("침공 알람: {}건 보냄", sent);
        return sent;
    }
}
