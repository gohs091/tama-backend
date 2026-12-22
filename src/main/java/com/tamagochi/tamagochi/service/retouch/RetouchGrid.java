package com.tamagochi.tamagochi.service.retouch;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class RetouchGrid {
    public static final int GRID = 64;
    public static final int CLEAR = 0;

    static final double CELL_SHARE = 0.9;
    static final double MAX_MIXED = 0.02;
    static final int MAX_PALETTE = 64;
    static final int MIN_SIDE = GRID * 4;
    static final int MAX_SIDE = 4096;

    private RetouchGrid() {}

    public record Grid(int width, int height, int[] cells, List<Integer> palette, boolean[] allowed) {

        public int paletteIndex(int cell) {
            return cell == CLEAR ? -1 : palette.indexOf(cell);
        }
    }

    public static Grid read(byte[] png) {
        BufferedImage src = decode(png);
        if (src == null) return null;
        int w = src.getWidth(), h = src.getHeight();
        if (w < MIN_SIDE || h < MIN_SIDE || w > MAX_SIDE || h > MAX_SIDE) return null;

        @SuppressWarnings("unchecked")
        Map<Integer, Integer>[] counts = new Map[GRID * GRID];
        int[] totals = new int[GRID * GRID];
        double cw = (double) w / GRID, ch = (double) h / GRID;
        int[] row = new int[w];
        for (int y = 0; y < h; y++) {
            int gy = Math.min(GRID - 1, (int) (y / ch));
            src.getRGB(0, y, w, 1, row, 0, w);
            for (int x = 0; x < w; x++) {
                int i = gy * GRID + Math.min(GRID - 1, (int) (x / cw));
                int p = row[x];
                int c = (p >>> 24) < 128 ? CLEAR : (p | 0xFF000000);
                Map<Integer, Integer> m = counts[i];
                if (m == null) counts[i] = m = new HashMap<>(4);
                m.merge(c, 1, Integer::sum);
                totals[i]++;
            }
        }

        int[] cells = new int[GRID * GRID];
        Map<Integer, Integer> uses = new HashMap<>();
        int drawn = 0, mixed = 0;
        for (int i = 0; i < cells.length; i++) {
            int best = CLEAR, bestN = -1;
            for (Map.Entry<Integer, Integer> e : counts[i].entrySet()) {
                if (e.getValue() > bestN) { bestN = e.getValue(); best = e.getKey(); }
            }
            boolean uniform = bestN >= totals[i] * CELL_SHARE;
            cells[i] = best;
            if (best != CLEAR || !uniform) {
                drawn++;
                if (!uniform) mixed++;
            }
            if (best != CLEAR) uses.merge(best, 1, Integer::sum);
        }
        if (drawn == 0 || mixed > drawn * MAX_MIXED || uses.size() > MAX_PALETTE) return null;

        List<Integer> palette = new ArrayList<>(uses.keySet());
        palette.sort((a, b) -> uses.get(b).equals(uses.get(a)) ? Integer.compare(a, b) : uses.get(b) - uses.get(a));

        boolean[] allowed = new boolean[GRID * GRID];
        for (int y = 0; y < GRID; y++) {
            for (int x = 0; x < GRID; x++) {
                if (cells[y * GRID + x] == CLEAR) continue;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = x + dx, ny = y + dy;
                        if (nx >= 0 && ny >= 0 && nx < GRID && ny < GRID) allowed[ny * GRID + nx] = true;
                    }
                }
            }
        }
        return new Grid(w, h, cells, List.copyOf(palette), allowed);
    }

    public static byte[] paint(byte[] original, Map<Integer, Integer> changes) {
        BufferedImage src = decode(original);
        if (src == null) throw new IllegalStateException("그림을 읽을 수 없어요.");
        int w = src.getWidth(), h = src.getHeight();
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        double cw = (double) w / GRID, ch = (double) h / GRID;
        int[] row = new int[w];
        for (int y = 0; y < h; y++) {
            int gy = Math.min(GRID - 1, (int) (y / ch));
            src.getRGB(0, y, w, 1, row, 0, w);
            for (int x = 0; x < w; x++) {
                Integer c = changes.get(gy * GRID + Math.min(GRID - 1, (int) (x / cw)));
                if (c != null) row[x] = c;
            }
            out.setRGB(0, y, w, 1, row, 0, w);
        }
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            if (!ImageIO.write(out, "png", bos)) throw new IllegalStateException("그림을 만들 수 없어요.");
            return bos.toByteArray();
        } catch (java.io.IOException e) {
            throw new IllegalStateException("그림을 만들 수 없어요.", e);
        }
    }

    public static Integer parseColor(String color) {
        if (color == null) return CLEAR;
        String s = color.trim();
        if (!s.matches("#[0-9a-fA-F]{6}")) return null;
        return 0xFF000000 | Integer.parseInt(s.substring(1), 16);
    }

    public static String hex(int color) {
        return color == CLEAR ? null : String.format("#%06x", color & 0xFFFFFF);
    }

    private static BufferedImage decode(byte[] bytes) {
        if (bytes == null || bytes.length == 0) return null;
        try {
            return ImageIO.read(new ByteArrayInputStream(bytes));
        } catch (Exception e) {
            return null;
        }
    }
}
