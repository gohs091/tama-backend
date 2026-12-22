package com.tamagochi.tamagochi.service.storage;

public final class PetImageUrls {

    private static volatile String cdnBase = "";
    private static volatile boolean uploadEnabled = false;

    private PetImageUrls() {
    }

    static void setCdnBase(String base) {
        cdnBase = base == null ? "" : (base.endsWith("/") ? base.substring(0, base.length() - 1) : base);
    }

    static void setUploadEnabled(boolean enabled) {
        uploadEnabled = enabled;
    }

    public static boolean uploadEnabled() {
        return uploadEnabled;
    }

    public static String of(String key) {
        if (key == null || key.isBlank() || cdnBase.isBlank()) return null;
        return cdnBase + "/" + key;
    }
}
