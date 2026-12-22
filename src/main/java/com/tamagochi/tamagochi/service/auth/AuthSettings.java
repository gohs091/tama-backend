package com.tamagochi.tamagochi.service.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class AuthSettings {

    private final boolean enabled;

    public AuthSettings(@Value("${tamagotchi.auth.enabled:true}") boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isEnabled() {
        return enabled;
    }
}
