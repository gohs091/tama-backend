package com.tamagochi.tamagochi.service.character;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class ImageJobResult {
    private final String status;
    private final String imageDataUrl;
    private final String error;
    private final String species;
    private final String facing;
    private final boolean solid;

    public static ImageJobResult pending() { return new ImageJobResult("PENDING", null, null, null, null, false); }
    public static ImageJobResult done(String url) { return new ImageJobResult("DONE", url, null, null, null, false); }
    public static ImageJobResult done(String url, String species) { return new ImageJobResult("DONE", url, null, species, null, false); }
    public static ImageJobResult done(String url, String species, String facing) { return new ImageJobResult("DONE", url, null, species, facing, false); }
    public static ImageJobResult done(String url, String species, String facing, boolean solid) { return new ImageJobResult("DONE", url, null, species, facing, solid); }
    public static ImageJobResult failed(String err) { return new ImageJobResult("FAILED", null, err, null, null, false); }
}
