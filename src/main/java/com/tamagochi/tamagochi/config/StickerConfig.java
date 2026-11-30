package com.tamagochi.tamagochi.config;

import com.tamagochi.tamagochi.domain.sticker.StickerCatalog;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 스티커 봉지 (tamagotchi.sticker.enabled, 기본 false). 꺼져 있으면 표를 읽지도 않고, API(StickerController) ·
 * StickerService · StickerPackDropService · StickerEventRecorder 빈이 없다. 광장 사냥은 StickerHuntHook 이 빈이 없는 것을 보고 아무것도 하지 않는다.
 * 새 테이블 일곱(sticker_*)은 엔티티라 꺼져 있어도 ddl-auto 가 빈 채로 만든다 (다른 테이블은 건드리지 않는다).
 */
@Configuration
@ConditionalOnProperty(name = "tamagotchi.sticker.enabled", havingValue = "true")
public class StickerConfig {

    @Bean
    public StickerCatalog stickerCatalog() {
        return StickerCatalog.load();
    }
}
