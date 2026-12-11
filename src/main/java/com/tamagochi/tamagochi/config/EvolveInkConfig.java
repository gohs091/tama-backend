package com.tamagochi.tamagochi.config;

import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionRules;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

/**
 * 진화에 드는 검은 잉크 (tamagotchi.evolve-ink.child · adult, 기본 1500 · 2000).
 * 진화 판정(서비스)과 상태 응답(정적 DTO)이 같은 값을 쓰도록 진화 규칙 쪽 정적 값에 넣는다 (FreeHatchConfig 와 같은 방식).
 */
@Configuration
public class EvolveInkConfig {

    public EvolveInkConfig(@Value("${tamagotchi.evolve-ink.child:1500}") int child,
                           @Value("${tamagotchi.evolve-ink.adult:2000}") int adult) {
        EvolutionRules.setEvolveInk(child, adult);
    }
}
