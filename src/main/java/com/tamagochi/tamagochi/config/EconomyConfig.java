package com.tamagochi.tamagochi.config;

import com.tamagochi.tamagochi.domain.economy.EconomyRules;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class EconomyConfig {

    @Bean
    public EconomyRules economyRules(
            @Value("${economy.hunt.pouch-per-kill:5}") int huntPouchPerKill,
            @Value("${economy.hunt.pouch-cap:100}") int huntPouchCap,
            @Value("${economy.hunt.pouch-ad-multiplier:3}") int huntPouchAdMultiplier,
            @Value("${economy.hunt.drain-every:5}") int huntDrainEvery,
            @Value("${economy.hunt.light-kills-per-day:0}") int huntLightKillsPerDay,
            @Value("${economy.hunt.painter-double-kills-per-day:-1}") int huntPainterDoubleKillsPerDay,
            @Value("${economy.spar.light-cost:10}") int sparLightCost,
            @Value("${economy.spar.light-rounds-per-day:0}") int sparLightRoundsPerDay,
            @Value("${economy.spar.rescue-per-day:20}") int sparRescuePerDay,
            @Value("${economy.spar.rescue-win-ink:30}") int sparRescueWinInk,
            @Value("${economy.spar.rescue-lose-ink:5}") int sparRescueLoseInk,
            @Value("${economy.attendance.enabled:false}") boolean attendanceEnabled,
            @Value("${economy.quest.enabled:false}") boolean questEnabled) {
        return new EconomyRules(huntPouchPerKill, huntPouchCap, huntPouchAdMultiplier, huntDrainEvery, huntLightKillsPerDay,
                huntPainterDoubleKillsPerDay, sparLightCost, sparLightRoundsPerDay,
                sparRescuePerDay, sparRescueWinInk, sparRescueLoseInk, attendanceEnabled, questEnabled);
    }
}
