package com.tamagochi.tamagochi.service.character;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

public final class SpriteHoles {

    private static final int VISIBLE = 128;

    private SpriteHoles() {}

    public static byte[] fillWhite(byte[] png) {
        if (png == null || png.length == 0) return png;
        try {
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(png));
            if (src == null) return png;
            int w = src.getWidth(), h = src.getHeight();
            int[] px = src.getRGB(0, 0, w, h, null, 0, w);
            if (!fillWhite(px, w, h)) return png;
            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            img.setRGB(0, 0, w, h, px, 0, w);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            ImageIO.write(img, "png", bos);
            return bos.toByteArray();
        } catch (Exception e) {
            return png;
        }
    }

    static boolean fillWhite(int[] px, int w, int h) {
        int n = w * h;
        boolean[] outside = new boolean[n];
        int[] queue = new int[n];
        int head = 0, tail = 0;
        for (int x = 0; x < w; x++) {
            tail = seed(px, outside, queue, tail, x);
            tail = seed(px, outside, queue, tail, (h - 1) * w + x);
        }
        for (int y = 0; y < h; y++) {
            tail = seed(px, outside, queue, tail, y * w);
            tail = seed(px, outside, queue, tail, y * w + w - 1);
        }
        while (head < tail) {
            int i = queue[head++];
            int x = i % w;
            if (x > 0) tail = seed(px, outside, queue, tail, i - 1);
            if (x < w - 1) tail = seed(px, outside, queue, tail, i + 1);
            if (i >= w) tail = seed(px, outside, queue, tail, i - w);
            if (i < n - w) tail = seed(px, outside, queue, tail, i + w);
        }
        boolean changed = false;
        for (int i = 0; i < n; i++) {
            if (outside[i] || (px[i] >>> 24) >= VISIBLE) continue;
            px[i] = 0xFFFFFFFF;
            changed = true;
        }
        return changed;
    }

    private static int seed(int[] px, boolean[] outside, int[] queue, int tail, int i) {
        if (outside[i] || (px[i] >>> 24) >= VISIBLE) return tail;
        outside[i] = true;
        queue[tail] = i;
        return tail + 1;
    }
}
