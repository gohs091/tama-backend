package com.tamagochi.tamagochi.config;

import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration
public class FreeHatchConfig {

    public FreeHatchConfig(@Value("${tamagotchi.free-hatch-after-hours:24}") int hours) {
        if (hours < 1) throw new IllegalArgumentException("tamagotchi.free-hatch-after-hours 는 1 이상이어야 합니다: " + hours);
        Tamagotchi.setFreeHatchAfter(Duration.ofHours(hours));
    }
}
