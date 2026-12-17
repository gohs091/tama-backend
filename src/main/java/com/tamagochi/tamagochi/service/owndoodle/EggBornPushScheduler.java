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

/**
 * 알에서 깨어난 끄적이가 기다린다는 알림 (2026-12-17). 그린 알이 깨어났는데 데려가지 않고 나간 사람에게, 그날과 다음 날 한 번씩 알린다.
 * 첫날에 알만 그려 두고 나간 사람이 돌아올 까닭이 된다 (기능성 알림으로 돌아온 방문은 자연 유입으로 센다).
 * 보낼지 말지(알림 켜짐 · 캠페인 승인 · 동의 · 방금 접속 · 아침 8시 ~ 밤 10시 · 하루 횟수)는 PushService.sendEvent 가 정한다:
 * 앱을 30분 안에 본 사람에게는 가지 않으니, 보는 동안 깨어난 알은 나간 지 30분 뒤에 간다.
 * 콘솔 캠페인(doodle-app-egg-born)이 승인돼 push.kinds 에 egg-born 을 적기 전까지는 아무것도 가지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EggBornPushScheduler {

    static final String KIND = "egg-born";
    /** 깨어난 지 이보다 오래된 알은 알리지 않는다 (그날과 다음 날까지) */
    static final int WITHIN_HOURS = 48;
    /** 이름으로 쓰기에 긴 글은 쓰지 않는다 */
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

    /** 보낸 수 */
    int tick(LocalDateTime now) {
        int sent = 0;
        for (OwnDoodle d : doodles.findByCreatedAtAfterAndBabyKeyIsNotNull(now.minusHours(WITHIN_HOURS))) {
            try {
                Tamagotchi pet = pets.findActiveByUserId(d.getUserId()).orElse(null);
                // 키우는 끄적이(마을 끄적이)가 있고, 이 알을 아직 한 번도 데려간 적이 없을 때만
                if (pet == null || pet.isDead() || pets.existsByOwnDoodleId(d.getPublicId())) continue;
                // 하루에 한 번: 같은 알이라도 날이 바뀌면 한 번 더 간다
                if (push.sendEvent(pet, KIND, d.getPublicId() + ":" + now.toLocalDate(), 1, now, nameOf(d.getKind()))) sent++;
            } catch (Exception e) {
                log.warn("알 알림: 처리 실패 - user={}: {}", d.getUserId(), e.getMessage());
            }
        }
        if (sent > 0) log.info("알 알림: {}건 보냄", sent);
        return sent;
    }

    /** 알림 글의 "{{petName}} 끄적이가 알에서 깨어났어요" 에 들어갈 말: 그린 것의 이름(강아지), 없거나 길면 "내가 그린" */
    static String nameOf(String kind) {
        String k = kind == null ? "" : kind.trim();
        return k.isEmpty() || k.length() > KIND_MAX || k.contains("\n") ? NO_KIND : k;
    }
}
