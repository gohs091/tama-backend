package com.tamagochi.tamagochi.config;

import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * 알이 된 뒤 이 시간이 지나면 붉은 잉크 없이 깨운다 (tamagotchi.free-hatch-after-hours, 기본 24).
 * 깨우기 판정(서비스)과 상태 응답(정적 DTO)이 같은 값을 쓰도록 끄적이 쪽 정적 값에 넣는다.
 */
@Configuration
public class FreeHatchConfig {

    public FreeHatchConfig(@Value("${tamagotchi.free-hatch-after-hours:24}") int hours) {
        if (hours < 1) throw new IllegalArgumentException("tamagotchi.free-hatch-after-hours 는 1 이상이어야 합니다: " + hours);
        Tamagotchi.setFreeHatchAfter(Duration.ofHours(hours));
    }
}
