package com.tamagochi.tamagochi.config;

import com.tamagochi.tamagochi.domain.sticker.StickerCatalog;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(name = "tamagotchi.sticker.enabled", havingValue = "true")
public class StickerConfig {

    @Bean
    public StickerCatalog stickerCatalog() {
        return StickerCatalog.load();
    }
}
