package com.tamagochi.tamagochi.service.character;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;

final class ChromaKey {
    enum Key {
        MAGENTA(0xFF00FF, "magenta (#FF00FF)", "magenta, hot pink or purple", "pink", "purple", "violet", "rainbow"),
        GREEN(0x00FF00, "green (#00FF00)", "bright green or lime", "green", "mint", "rainbow");

        final int rgb;
        final String name;
        final String banned;
        final String[] factionWords;

        Key(int rgb, String name, String banned, String... factionWords) {
            this.rgb = rgb;
            this.name = name;
            this.banned = banned;
            this.factionWords = factionWords;
        }
    }

    private static final int TOLERANCE = 100;
    private static final double MIN_BORDER_SHARE = 0.9;
    static final double MIN_BODY_SHARE = 0.05;
    static final double MAX_ENCLOSED_SHARE = 0.12;
    private static final double MIN_DOODLE_SHARE = 0.005;

    private ChromaKey() {}

    static String prompt(String prompt, Key key) {
        return prompt.replace("transparent background",
                "a perfectly flat, solid pure " + key.name + " background covering the whole canvas edge to edge with no gradient, " +
                "no shadow and no texture, and the same flat " + key.name.substring(0, key.name.indexOf(' ')) +
                " showing through every open gap between body parts (between legs, between wheels, inside a curled tail); " +
                "never use " + key.banned + " anywhere on the character itself");
    }

    static Key pick(byte[] doodle) {
        try {
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(doodle));
            if (src == null) return Key.MAGENTA;
            int w = src.getWidth(), h = src.getHeight();
            return pick(src.getRGB(0, 0, w, h, null, 0, w));
        } catch (Exception e) {
            return Key.MAGENTA;
        }
    }

    static Key pick(byte[] doodle, String factionColors) {
        String colors = factionColors == null ? "" : factionColors.toLowerCase();
        java.util.List<Key> allowed = new java.util.ArrayList<>();
        for (Key key : Key.values()) {
            boolean clash = false;
            for (String word : key.factionWords) if (colors.contains(word)) clash = true;
            if (!clash) allowed.add(key);
        }
        if (allowed.isEmpty()) return null;
        if (allowed.size() == 1) return allowed.get(0);
        return pick(doodle);
    }

    static Key pick(int[] px) {
        int[] counts = new int[512];
        for (int p : px) counts[(((p >> 16) & 255) >> 5) << 6 | (((p >> 8) & 255) >> 5) << 3 | ((p & 255) >> 5)]++;
        Key best = Key.MAGENTA;
        long bestDistance = -1;
        for (Key key : Key.values()) {
            long nearest = Long.MAX_VALUE;
            for (int bin = 0; bin < counts.length; bin++) {
                if (counts[bin] < px.length * MIN_DOODLE_SHARE) continue;
                int r = ((bin >> 6) & 7) * 32 + 16, g = ((bin >> 3) & 7) * 32 + 16, b = (bin & 7) * 32 + 16;
                if (Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) < 64) continue;
                int dr = r - ((key.rgb >> 16) & 255), dg = g - ((key.rgb >> 8) & 255), db = b - (key.rgb & 255);
                nearest = Math.min(nearest, (long) dr * dr + dg * dg + db * db);
            }
            if (nearest > bestDistance) { bestDistance = nearest; best = key; }
        }
        return best;
    }

    static byte[] cut(byte[] png) {
        try {
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(png));
            if (src == null) return null;
            int w = src.getWidth(), h = src.getHeight();
            int[] px = src.getRGB(0, 0, w, h, null, 0, w);
            if (!cut(px, w, h)) return null;
            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            img.setRGB(0, 0, w, h, px, 0, w);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            ImageIO.write(img, "png", bos);
            return bos.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    static boolean cut(int[] px, int w, int h) {
        int[] border = new int[2 * w + 2 * h];
        int n = 0;
        for (int x = 0; x < w; x++) { border[n++] = px[x]; border[n++] = px[(h - 1) * w + x]; }
        for (int y = 0; y < h; y++) { border[n++] = px[y * w]; border[n++] = px[y * w + w - 1]; }
        int r = median(border, 16), g = median(border, 8), b = median(border, 0);
        int near = 0;
        for (int p : border) if (isBackground(p, r, g, b)) near++;
        if (near < border.length * MIN_BORDER_SHARE) return false;
        for (int i = 0; i < px.length; i++) if (isBackground(px[i], r, g, b)) px[i] = 0;
        return !overCut(px, w, h);
    }

    static boolean overCut(int[] px, int w, int h) {
        int total = w * h;
        boolean[] outside = new boolean[total];
        int[] queue = new int[total];
        int head = 0, tail = 0;
        for (int x = 0; x < w; x++) { tail = seed(px, outside, queue, tail, x); tail = seed(px, outside, queue, tail, (h - 1) * w + x); }
        for (int y = 0; y < h; y++) { tail = seed(px, outside, queue, tail, y * w); tail = seed(px, outside, queue, tail, y * w + w - 1); }
        while (head < tail) {
            int i = queue[head++];
            int x = i % w;
            if (x > 0) tail = seed(px, outside, queue, tail, i - 1);
            if (x < w - 1) tail = seed(px, outside, queue, tail, i + 1);
            if (i >= w) tail = seed(px, outside, queue, tail, i - w);
            if (i < total - w) tail = seed(px, outside, queue, tail, i + w);
        }
        int body = 0, enclosed = 0;
        for (int i = 0; i < total; i++) {
            if (px[i] != 0) body++;
            else if (!outside[i]) enclosed++;
        }
        return body < total * MIN_BODY_SHARE || enclosed > body * MAX_ENCLOSED_SHARE;
    }

    private static int seed(int[] px, boolean[] outside, int[] queue, int tail, int i) {
        if (outside[i] || px[i] != 0) return tail;
        outside[i] = true;
        queue[tail] = i;
        return tail + 1;
    }

    private static boolean isBackground(int p, int r, int g, int b) {
        int dr = ((p >> 16) & 255) - r, dg = ((p >> 8) & 255) - g, db = (p & 255) - b;
        return dr * dr + dg * dg + db * db <= TOLERANCE * TOLERANCE;
    }

    private static int median(int[] px, int shift) {
        int[] v = new int[px.length];
        for (int i = 0; i < px.length; i++) v[i] = (px[i] >> shift) & 255;
        Arrays.sort(v);
        return v[v.length / 2];
    }
}
