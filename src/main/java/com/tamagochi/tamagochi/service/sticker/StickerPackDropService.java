package com.tamagochi.tamagochi.service.sticker;

import com.tamagochi.tamagochi.domain.sticker.StickerHuntDrop;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.concurrent.ThreadLocalRandom;

/**
 * 광장 사냥 한 마리마다 스티커 덤을 따로 두 번 굴린다 (설계 3판 4절): 봉지 쿠폰 한 장 · 스티커 한 장.
 * 확률은 봉지 표(hunt.couponChance · stickerChance)에 있고, 설정 tamagotchi.sticker.hunt-enabled(기본 false)가 꺼져 있으면 0 이다.
 * tamagotchi.sticker.enabled 가 true 일 때만 만들어진다.
 * 대부분의 마리는 난수 둘로 끝난다(DB 없음). 걸렸을 때만 StickerService.huntDrop 이 새 트랜잭션에서 하루 상한을 보고 넣는다.
 */
@Service
@ConditionalOnProperty(name = "tamagotchi.sticker.enabled", havingValue = "true")
public class StickerPackDropService {

    private final StickerService stickerService;
    private final double couponChance;
    private final double stickerChance;

    public StickerPackDropService(StickerService stickerService) {
        this.stickerService = stickerService;
        this.couponChance = stickerService.huntCouponChance().doubleValue();
        this.stickerChance = stickerService.huntStickerChance().doubleValue();
    }

    public boolean on() {
        return couponChance > 0 || stickerChance > 0;
    }

    /** 이번 마리의 덤 (없으면 null) */
    public StickerHuntDrop roll(long userId, String enemyKey) {
        if (!on()) return null;
        ThreadLocalRandom r = ThreadLocalRandom.current();
        return roll(userId, enemyKey, r.nextDouble(), r.nextDouble(), r.nextDouble());
    }

    /** u1: 쿠폰을 굴린 값, u2: 스티커를 굴린 값, pick: 스티커라면 어느 것인지 (모두 0 이상 1 미만). 테스트가 직접 넣는다 */
    StickerHuntDrop roll(long userId, String enemyKey, double u1, double u2, double pick) {
        if (!on()) return null;
        int killNo = countKill(userId);
        boolean coupon = u1 < couponChance;
        boolean sticker = u2 < stickerChance;
        if (!coupon && !sticker) return null;   // 대부분의 마리는 여기서 끝난다 (DB 없음)
        return stickerService.huntDrop(userId, enemyKey, coupon, sticker, pick, killNo);
    }

    // ── 그날 몇 마리째인가 (기록용. 메모리에서만 센다: 서버가 다시 켜지면 0 부터)

    private final java.util.concurrent.ConcurrentHashMap<Long, Integer> killsToday = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile java.time.LocalDate killDay;

    int countKill(long userId) {
        java.time.LocalDate today = java.time.LocalDate.now(StickerService.KST);
        if (!today.equals(killDay)) {   // 날이 바뀌면 비운다 (어제 센 것이 남지 않게)
            synchronized (this) {
                if (!today.equals(killDay)) {
                    killsToday.clear();
                    killDay = today;
                }
            }
        }
        return killsToday.merge(userId, 1, Integer::sum);
    }
}
