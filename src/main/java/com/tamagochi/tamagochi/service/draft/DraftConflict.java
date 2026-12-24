package com.tamagochi.tamagochi.service.draft;

import lombok.Getter;

@Getter
public class DraftConflict extends RuntimeException {

    private final String code;
    private final String key;
    private final transient Object state;

    public DraftConflict(String code, String message, String key, Object state) {
        super(message);
        this.code = code;
        this.key = key;
        this.state = state;
    }
}
