package com.tamagochi.tamagochi.service.draft;

import com.tamagochi.tamagochi.domain.draft.DraftRules;
import com.tamagochi.tamagochi.domain.sticker.StickerCatalog;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 오늘의 드래프트 (tamagotchi.draft.enabled, 기본 false · 운영 기본 끔). 듀얼(tamagotchi.duel.enabled)도 켜져 있어야 한다.
 * 꺼져 있으면 규칙 표를 읽지도 않고 /api/duel/draft/** 빈이 없다 (404). 새 테이블 둘(draft_run · draft_game)은 엔티티라 꺼져 있어도 빈 채로 생긴다.
 * 계책 등급은 스티커 표를 쓴다 (스티커가 꺼져 있어 빈이 없으면 표를 직접 읽는다).
 */
@Configuration
@ConditionalOnProperty(name = {"tamagotchi.duel.enabled", "tamagotchi.draft.enabled"}, havingValue = "true")
public class DraftConfig {

    @Bean
    public DraftRules draftRules(ObjectProvider<StickerCatalog> catalog) {
        return DraftRules.load(catalog.getIfAvailable(StickerCatalog::load));
    }
}
