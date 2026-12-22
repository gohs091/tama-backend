package com.tamagochi.tamagochi.service.draft;

import com.tamagochi.tamagochi.domain.draft.DraftRules;
import com.tamagochi.tamagochi.domain.sticker.StickerCatalog;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(name = {"tamagotchi.duel.enabled", "tamagotchi.draft.enabled"}, havingValue = "true")
public class DraftConfig {

    @Bean
    public DraftRules draftRules(ObjectProvider<StickerCatalog> catalog) {
        return DraftRules.load(catalog.getIfAvailable(StickerCatalog::load));
    }
}
