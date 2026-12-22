package com.tamagochi.tamagochi.domain.tamagotchi;

import java.time.Duration;

public record VitalsRule(
        int satietyMinutesPerPoint,
        int strengthMinutesPerPoint,
        Duration deathAfterEmpty,
        int poopIntervalMinutes,
        int maxPoop,
        Duration maxTickGap
) {
}
