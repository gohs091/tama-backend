package com.tamagochi.tamagochi.service.lunch;

import com.tamagochi.tamagochi.domain.user.User;
import org.springframework.stereotype.Component;

@Component
public class HamsterReward {
    public static final int BAG_BONUS = 1;

    public boolean rescued(User user) {
        return false;
    }
}
