package com.tamagochi.tamagochi.service.invasion;

import com.tamagochi.tamagochi.domain.invasion.InvasionState;
import com.tamagochi.tamagochi.repository.invasion.InvasionStateRepository;
import com.tamagochi.tamagochi.repository.owndoodle.OwnDoodleRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 이야기의 1부 · 2부 (2026-12-11 주인). 1부: 받은 스타팅을 키워 카트리지 주식회사의 침공을 막는다. 사장을 처음 이기면 스타팅이 상처로 쓰러지고
 * 알이 남는다 → 2부: 그 알에 나만의 끄적이를 그린다 (처음 한 마리는 값 없음).
 * <p>
 * 1부 동안 잠기는 것: 잉크 발라 진화(InkLookService) · 나만의 끄적이 새로 그리기(OwnDoodleService).
 * 다만 이미 값을 내고 나만의 끄적이를 그린 사람은 2부에 있는 것으로 본다 (낸 값으로 산 것을 막지 않는다).
 * 침공이 꺼진 곳(tamagotchi.invasion.enabled=false)에는 이야기가 없어서 아무것도 잠그지 않는다.
 */
@Component
public class StoryProgress {

    private final InvasionStateRepository states;
    private final OwnDoodleRepository doodles;
    private final boolean enabled;

    public StoryProgress(InvasionStateRepository states, OwnDoodleRepository doodles,
                         @Value("${tamagotchi.invasion.enabled:false}") boolean enabled) {
        this.states = states;
        this.doodles = doodles;
        this.enabled = enabled;
    }

    /** 사장을 이긴 적이 있다 */
    public boolean bossBeaten(Long userId) {
        return states.findByUserId(userId).map(InvasionState::isBossBeaten).orElse(false);
    }

    /** 2부에 있다: 잉크 진화 · 그리기가 열린다 (침공이 꺼져 있으면 늘 그렇다) */
    public boolean opened(Long userId) {
        return !enabled || bossBeaten(userId) || doodles.countByUserId(userId) > 0;
    }

    /** 다음 나만의 끄적이를 값 없이 그린다: 사장을 이겼고 아직 한 마리도 그린 적이 없다 (쓰러진 스타팅이 남긴 알) */
    public boolean freeDraw(Long userId) {
        return enabled && bossBeaten(userId) && doodles.countByUserId(userId) == 0;
    }
}
