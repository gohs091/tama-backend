package com.tamagochi.tamagochi.exception;

import lombok.Getter;

@Getter
public class CodedException extends IllegalStateException {

    private final String code;

    public CodedException(String code, String message) {
        super(message);
        this.code = code;
    }
}
