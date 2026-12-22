package com.tamagochi.tamagochi.service.character;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayDeque;

final class SpriteAlpha {

    private static final int VISIBLE = 128;
    private static final int COLOR_TRUSTED = 40;
    private static final int FAINT_ALPHA = 8;
    private static final double MIN_FAINT_SHARE = 0.075;
    private static final int MIN_MEAN_ALPHA = 11;
    private static final double FLOOR_ZONE = 0.15;

    private SpriteAlpha() {}

    static byte[] clean(byte[] png) {
        try {
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(png));
            if (src == null) return null;
            int w = src.getWidth(), h = src.getHeight();
            int[] px = src.getRGB(0, 0, w, h, null, 0, w);
            int[] out = clean(px, w, h);
            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            img.setRGB(0, 0, w, h, out, 0, w);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            ImageIO.write(img, "png", bos);
            return bos.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    static int[] clean(int[] px, int w, int h) {
        int n = w * h;
        boolean[] visible = new boolean[n];
        int top = h, bottom = -1;
        for (int i = 0; i < n; i++) {
            if ((px[i] >>> 24) >= VISIBLE) {
                visible[i] = true;
                int y = i / w;
                if (y < top) top = y;
                if (y > bottom) bottom = y;
            }
        }
        int[] out = new int[n];
        if (bottom < 0) return out;

        boolean[] outside = floodOutside(visible, w, h);
        int floorLine = bottom - (int) ((bottom - top) * FLOOR_ZONE);

        boolean[] fill = new boolean[n];
        boolean[] seen = new boolean[n];
        ArrayDeque<Integer> q = new ArrayDeque<>();
        int[] members = new int[n];
        for (int s = 0; s < n; s++) {
            if (visible[s] || outside[s] || seen[s]) continue;
            int count = 0, lowest = 0, faint = 0;
            long alphaSum = 0;
            seen[s] = true;
            q.add(s);
            while (!q.isEmpty()) {
                int i = q.poll();
                members[count++] = i;
                int y = i / w;
                if (y > lowest) lowest = y;
                int a = px[i] >>> 24;
                alphaSum += a;
                if (a >= FAINT_ALPHA) faint++;
                for (int j : neighbors(i, w, h)) {
                    if (j >= 0 && !visible[j] && !outside[j] && !seen[j]) { seen[j] = true; q.add(j); }
                }
            }
            boolean looksLikeHole = (double) faint / count >= MIN_FAINT_SHARE && alphaSum / count >= MIN_MEAN_ALPHA;
            if (lowest < floorLine && looksLikeHole) for (int k = 0; k < count; k++) fill[members[k]] = true;
        }

        int[] rgb = new int[n];
        boolean[] colored = new boolean[n];
        for (int i = 0; i < n; i++) {
            if (visible[i] || (fill[i] && (px[i] >>> 24) >= COLOR_TRUSTED)) { rgb[i] = px[i] & 0xFFFFFF; colored[i] = true; }
        }
        ArrayDeque<Integer> bfs = new ArrayDeque<>();
        for (int i = 0; i < n; i++) if (colored[i]) bfs.add(i);
        while (!bfs.isEmpty()) {
            int i = bfs.poll();
            for (int j : neighbors(i, w, h)) {
                if (j >= 0 && fill[j] && !colored[j]) { rgb[j] = rgb[i]; colored[j] = true; bfs.add(j); }
            }
        }
        for (int i = 0; i < n; i++) {
            if (visible[i] || (fill[i] && colored[i])) out[i] = 0xFF000000 | rgb[i];
        }
        return out;
    }

    private static boolean[] floodOutside(boolean[] visible, int w, int h) {
        boolean[] outside = new boolean[w * h];
        ArrayDeque<Integer> q = new ArrayDeque<>();
        for (int x = 0; x < w; x++) { seed(x, 0, w, visible, outside, q); seed(x, h - 1, w, visible, outside, q); }
        for (int y = 0; y < h; y++) { seed(0, y, w, visible, outside, q); seed(w - 1, y, w, visible, outside, q); }
        while (!q.isEmpty()) {
            int i = q.poll();
            for (int j : neighbors(i, w, h)) {
                if (j >= 0 && !visible[j] && !outside[j]) { outside[j] = true; q.add(j); }
            }
        }
        return outside;
    }

    private static void seed(int x, int y, int w, boolean[] visible, boolean[] outside, ArrayDeque<Integer> q) {
        int i = y * w + x;
        if (!visible[i] && !outside[i]) { outside[i] = true; q.add(i); }
    }

    private static int[] neighbors(int i, int w, int h) {
        int x = i % w, y = i / w;
        return new int[]{
                x > 0 ? i - 1 : -1,
                x < w - 1 ? i + 1 : -1,
                y > 0 ? i - w : -1,
                y < h - 1 ? i + w : -1};
    }
}
