package com.tamagochi.tamagochi.service.sticker;

import com.tamagochi.tamagochi.domain.sticker.StickerHuntDrop;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.concurrent.ThreadLocalRandom;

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

    public StickerHuntDrop roll(long userId, String enemyKey) {
        if (!on()) return null;
        ThreadLocalRandom r = ThreadLocalRandom.current();
        return roll(userId, enemyKey, r.nextDouble(), r.nextDouble(), r.nextDouble());
    }

    StickerHuntDrop roll(long userId, String enemyKey, double u1, double u2, double pick) {
        if (!on()) return null;
        int killNo = countKill(userId);
        boolean coupon = u1 < couponChance;
        boolean sticker = u2 < stickerChance;
        if (!coupon && !sticker) return null;
        return stickerService.huntDrop(userId, enemyKey, coupon, sticker, pick, killNo);
    }

    private final java.util.concurrent.ConcurrentHashMap<Long, Integer> killsToday = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile java.time.LocalDate killDay;

    int countKill(long userId) {
        java.time.LocalDate today = java.time.LocalDate.now(StickerService.KST);
        if (!today.equals(killDay)) {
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
