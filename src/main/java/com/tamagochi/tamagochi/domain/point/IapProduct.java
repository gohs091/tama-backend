package com.tamagochi.tamagochi.domain.point;

import java.util.Arrays;
import java.util.Optional;

public enum IapProduct {
    RED_INK_10("ait.0000032667.a43f662f.e3e8089345.3031847883", 10, 1500, 1100),
    RED_INK_33("ait.0000032667.c26f773b.ab0e80b6a6.3031873797", 33, 4500, 3300),
    RED_INK_60("ait.0000032667.d39fae7b.06eeca7735.3031999667", 60, 8000, 5500);

    private final String sku;
    private final int redInk;
    private final int legacyPoints;
    private final int priceWon;

    IapProduct(String sku, int redInk, int legacyPoints, int priceWon) {
        this.sku = sku;
        this.redInk = redInk;
        this.legacyPoints = legacyPoints;
        this.priceWon = priceWon;
    }

    public String getSku() {
        return sku;
    }

    public int getRedInk() {
        return redInk;
    }

    public int getLegacyPoints() {
        return legacyPoints;
    }

    public int getPriceWon() {
        return priceWon;
    }

    public String getDisplayName() {
        return "붉은 잉크 " + redInk + "개";
    }

    public static Optional<IapProduct> findBySku(String sku) {
        return Arrays.stream(values()).filter(p -> p.sku.equals(sku)).findFirst();
    }

    public static Optional<IapProduct> findByGranted(int amount, boolean redInk) {
        return Arrays.stream(values()).filter(p -> (redInk ? p.redInk : p.legacyPoints) == amount).findFirst();
    }
}
