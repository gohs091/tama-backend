package com.tamagochi.tamagochi.service.sticker;

import com.tamagochi.tamagochi.domain.sticker.StickerHuntDrop;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class StickerHuntHook {

    private final ObjectProvider<StickerPackDropService> drops;

    public StickerHuntHook(ObjectProvider<StickerPackDropService> drops) {
        this.drops = drops;
    }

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
