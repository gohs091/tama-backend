package com.tamagochi.tamagochi.domain.sticker;

import java.util.Set;

public enum StickerEventType {
    STARTER(false, Set.of()),
    HALF(false, Set.of()),
    FULL(false, Set.of()),
    EXCHANGE(false, Set.of()),

    SHOP_OPEN(true, Set.of()),
    ODDS_VIEW(true, Set.of("TIERS", "CARDS", "CONTENTS")),
    BUY_CANCEL(true, Set.of("INK", "RED_INK", "COUPON")),
    ALBUM_OPEN(true, Set.of()),
    OPEN_SHOW(true, Set.of("SKIP", "FULL"));

    private final boolean fromApp;
    private final Set<String> details;

    StickerEventType(boolean fromApp, Set<String> details) {
        this.fromApp = fromApp;
        this.details = details;
    }

    public boolean fromApp() {
        return fromApp;
    }

    public Set<String> details() {
        return details;
    }
}
