package com.tamagochi.tamagochi.service.character;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.Arrays;

final class SpriteOutline {

    private static final int VISIBLE = 128;
    static final int MIN_CONTRAST = 25;
    static final int TOLERANCE = 40;
    static final double MIN_SHARE = 0.6;

    private SpriteOutline() {}

    static boolean lost(byte[] reference, byte[] result) {
        int[][] ref = lumas(reference), out = lumas(result);
        if (ref == null || out == null || ref[0].length == 0 || ref[1].length == 0 || out[0].length == 0) return false;
        int refEdge = median(ref[0]), refInside = median(ref[1]);
        if (refInside - refEdge < MIN_CONTRAST) return false;
        return share(out[0], refEdge + TOLERANCE) < MIN_SHARE;
    }

    static double share(int[] edgeLumas, int limit) {
        if (edgeLumas.length == 0) return 0;
        int dark = 0;
        for (int l : edgeLumas) if (l <= limit) dark++;
        return (double) dark / edgeLumas.length;
    }

    static int[][] lumas(byte[] png) {
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
            if (img == null) return null;
            int w = img.getWidth(), h = img.getHeight();
            return lumas(img.getRGB(0, 0, w, h, null, 0, w), w, h);
        } catch (Exception e) {
            return null;
        }
    }

    static int[][] lumas(int[] px, int w, int h) {
        int[] edge = new int[px.length], inside = new int[px.length];
        int ne = 0, ni = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int p = px[y * w + x];
                if ((p >>> 24) < VISIBLE) continue;
                boolean onEdge = x == 0 || y == 0 || x == w - 1 || y == h - 1
                        || (px[y * w + x - 1] >>> 24) < VISIBLE || (px[y * w + x + 1] >>> 24) < VISIBLE
                        || (px[(y - 1) * w + x] >>> 24) < VISIBLE || (px[(y + 1) * w + x] >>> 24) < VISIBLE;
                int luma = (((p >> 16) & 255) * 30 + ((p >> 8) & 255) * 59 + (p & 255) * 11) / 100;
                if (onEdge) edge[ne++] = luma; else inside[ni++] = luma;
            }
        }
        return new int[][]{Arrays.copyOf(edge, ne), Arrays.copyOf(inside, ni)};
    }

    private static int median(int[] values) {
        int[] sorted = values.clone();
        Arrays.sort(sorted);
        return sorted[sorted.length / 2];
    }
}
