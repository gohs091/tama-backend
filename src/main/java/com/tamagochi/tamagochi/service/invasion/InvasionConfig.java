package com.tamagochi.tamagochi.service.invasion;

import com.tamagochi.tamagochi.domain.economy.MasteryRules;
import com.tamagochi.tamagochi.domain.invasion.InvasionRules;
import com.tamagochi.tamagochi.domain.sticker.StickerCatalog;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(name = "tamagotchi.invasion.enabled", havingValue = "true")
public class InvasionConfig {

    @Bean
    public InvasionRules invasionRules(ObjectProvider<StickerCatalog> catalog) {
        return InvasionRules.load(catalog.getIfAvailable(StickerCatalog::load));
    }

    @Bean
    public MasteryRules masteryRules() {
        return MasteryRules.load();
    }
}
