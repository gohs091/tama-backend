package com.tamagochi.tamagochi.config;

import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionRules;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

@Configuration
public class EvolveInkConfig {

    public EvolveInkConfig(@Value("${tamagotchi.evolve-ink.child:1500}") int child,
                           @Value("${tamagotchi.evolve-ink.adult:2000}") int adult) {
        EvolutionRules.setEvolveInk(child, adult);
    }
}
