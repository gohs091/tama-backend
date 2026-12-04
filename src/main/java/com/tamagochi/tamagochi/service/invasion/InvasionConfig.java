package com.tamagochi.tamagochi.service.invasion;

import com.tamagochi.tamagochi.domain.invasion.InvasionRules;
import com.tamagochi.tamagochi.domain.sticker.StickerCatalog;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 침공 (tamagotchi.invasion.enabled, 운영 기본 끔). 꺼져 있으면 규칙 표를 읽지도 않고 /api/invasion/** 빈이 없다 (404).
 * 새 테이블(invasion_state)은 엔티티라 꺼져 있어도 빈 채로 생긴다.
 * 응원카드의 이름 · 등급은 카드 표(duel/stickers.json)를 쓴다 (그 기능이 꺼져 있어 빈이 없으면 표를 직접 읽는다).
 */
@Configuration
@ConditionalOnProperty(name = "tamagotchi.invasion.enabled", havingValue = "true")
public class InvasionConfig {

    @Bean
    public InvasionRules invasionRules(ObjectProvider<StickerCatalog> catalog) {
        return InvasionRules.load(catalog.getIfAvailable(StickerCatalog::load));
    }
}
