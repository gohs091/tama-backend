package com.tamagochi.tamagochi.service.character;

public class PhotoRejectedException extends IllegalStateException {
    public static final String PREFIX = "PHOTO_REJECTED:";

    private final String reason;

    public PhotoRejectedException(String reason) {
        super(PREFIX + (reason == null ? "no_subject" : reason));
        this.reason = reason == null ? "no_subject" : reason;
    }

    public String reason() {
        return reason;
    }
}
