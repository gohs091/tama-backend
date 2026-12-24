package com.tamagochi.tamagochi.service.character;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.Map;

final class SpriteBackdrop {
    static final int[] CANDIDATES = {0xD9D9D9, 0xBFD9EC, 0xD9C7B0, 0x9FB8A8, 0x6F7F8F};
    static final double FAR_ENOUGH = 60;
    private static final double MAJOR_SHARE = 0.01;
    private static final int VISIBLE = 128;

    private SpriteBackdrop() {}

    static byte[] flatten(byte[] image) {
        return flatten(image, null);
    }

    static byte[] flatten(byte[] image, Integer rgb) {
        try {
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(image));
            if (src == null || !src.getColorModel().hasAlpha()) return null;
            int w = src.getWidth(), h = src.getHeight();
            int[] px = src.getRGB(0, 0, w, h, null, 0, w);
            boolean anyClear = false;
            for (int p : px) if ((p >>> 24) < VISIBLE) { anyClear = true; break; }
            if (!anyClear) return null;
            int backdrop = 0xFF000000 | (rgb != null ? rgb : pick(px));
            for (int i = 0; i < px.length; i++) px[i] = (px[i] >>> 24) >= VISIBLE ? 0xFF000000 | px[i] : backdrop;
            BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            out.setRGB(0, 0, w, h, px, 0, w);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            ImageIO.write(out, "png", bos);
            return bos.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    static int pick(int[] argb) {
        Map<Integer, int[]> bins = new HashMap<>();
        int opaque = 0;
        for (int p : argb) {
            if ((p >>> 24) < VISIBLE) continue;
            opaque++;
            int r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255;
            int[] s = bins.computeIfAbsent(((r >> 4) << 8) | ((g >> 4) << 4) | (b >> 4), k -> new int[4]);
            s[0]++; s[1] += r; s[2] += g; s[3] += b;
        }
        if (opaque == 0) return CANDIDATES[0];
        int best = CANDIDATES[0];
        double bestGap = -1;
        for (int c : CANDIDATES) {
            int cr = (c >> 16) & 255, cg = (c >> 8) & 255, cb = c & 255;
            double gap = Double.MAX_VALUE;
            for (int[] s : bins.values()) {
                if (s[0] < opaque * MAJOR_SHARE) continue;
                double dr = cr - (double) s[1] / s[0], dg = cg - (double) s[2] / s[0], db = cb - (double) s[3] / s[0];
                gap = Math.min(gap, Math.sqrt(dr * dr + dg * dg + db * db));
            }
            if (gap >= FAR_ENOUGH) return c;
            if (gap > bestGap) { bestGap = gap; best = c; }
        }
        return best;
    }
}
