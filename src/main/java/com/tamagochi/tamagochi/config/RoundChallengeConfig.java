package com.tamagochi.tamagochi.config;

import com.tamagochi.tamagochi.domain.economy.RoundChallengeRules;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RoundChallengeConfig {

    @Bean
    public RoundChallengeRules roundChallengeRules() {
        return RoundChallengeRules.load();
    }
}
