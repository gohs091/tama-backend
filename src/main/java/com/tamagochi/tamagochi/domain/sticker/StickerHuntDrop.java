package com.tamagochi.tamagochi.domain.sticker;

import com.fasterxml.jackson.annotation.JsonProperty;

public record StickerHuntDrop(Coupon coupon, Sticker sticker) {
    public record Coupon(String pack, int count) {}

    public record Sticker(String id, String name, String emoji, String tier, @JsonProperty("isNew") boolean isNew, int dust) {}
}
