package com.tamagochi.tamagochi.service.sticker;

import com.tamagochi.tamagochi.domain.sticker.StickerHuntDrop;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 광장 사냥(HuntService)이 부르는 스티커 덤 자리 (아주 드물게 봉지 쿠폰이나 스티커 한 장). 원래 사냥에 끼어들지 않는다:
 * - 스티커 기능이 꺼져 있으면(StickerPackDropService 빈이 없으면) 아무것도 하지 않고 null (DB 없음).
 * - 예외를 던지지 않는다. 스티커 쪽이 실패하면 로그만 남기고 null 이라 사냥의 경험치 · 잉크는 그대로다
 *   (넣는 일은 새 트랜잭션이라 사냥의 트랜잭션을 되돌리지도 않는다).
 */
@Slf4j
@Component
public class StickerHuntHook {

    private final ObjectProvider<StickerPackDropService> drops;

    public StickerHuntHook(ObjectProvider<StickerPackDropService> drops) {
        this.drops = drops;
    }

    /** 이번 마리의 덤 (없거나 꺼져 있거나 실패하면 null) */
    public StickerHuntDrop pick(long userId, String enemyKey) {
        try {
            StickerPackDropService d = drops.getIfAvailable();
            return d == null ? null : d.roll(userId, enemyKey);
        } catch (RuntimeException e) {
            log.warn("스티커 덤 실패 (사냥은 그대로) - user: {}, enemy: {}", userId, enemyKey, e);
            return null;
        }
    }
}
