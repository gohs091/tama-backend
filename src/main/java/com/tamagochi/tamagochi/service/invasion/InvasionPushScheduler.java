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

/**
 * 침공이 곧 온다는 알람 (2026-12-03 주인: 침공 30분 전 알람 — 배를 채워 두라는 뜻). 1분마다 "침공이 soonSeconds 안에 오는 사람"을 찾아 한 침공에 한 번 보낸다.
 * 보낼지 말지(알림 켜짐 · 캠페인 승인 · 동의 · 방금 접속 · 시간대 · 하루 횟수)는 PushService.sendEvent 가 정한다.
 * 콘솔 캠페인이 승인돼 push.kinds 에 invasion 을 적기 전까지는 아무것도 가지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tamagotchi.invasion.enabled", havingValue = "true")
public class InvasionPushScheduler {

    static final String KIND = "invasion";
    /** 하루에 이보다 많이 보내지 않는다 (침공은 하루에 여러 번 온다: 다 알리면 시끄럽다. 임시값) */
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

    /** 보낸 수 */
    int tick(LocalDateTime now) {
        int sent = 0;
        for (InvasionState s : states.findSoon(now, now.plusSeconds(rules.soonSeconds()))) {
            try {
                Tamagotchi pet = pets.findActiveByUserId(s.getUserId()).orElse(null);
                // 이 기록의 끄적이가 지금도 침공을 받는 아이일 때만 (바뀌었거나 알이면 다음에 들어올 때 새로 맞춘다)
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
