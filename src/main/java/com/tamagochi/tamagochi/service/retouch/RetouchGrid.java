package com.tamagochi.tamagochi.service.retouch;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 끄적이 그림을 칸으로 읽고, 고친 칸을 그림에 칠한다 (순수 계산, DB · 네트워크 없음).
 * 서버는 AI 그림을 PixelSnap 으로 64×64 칸(1024px 이면 한 칸 16px), 최대 16색으로 다시 찍는다.
 * 그 전에 만든 그림(2026-11-10 이전)이나 다시 찍기가 실패한 그림은 매끈해서 칸이 없다: 칸마다 거의 한 색인지 보고 가른다.
 * 점 (x, y) 가 속한 칸은 PixelSnap 이 칠할 때와 같이 floor(x / 칸 폭) 이다.
 */
public final class RetouchGrid {

    /** 한 변의 칸 수 (PixelSnap.GRID 와 같다) */
    public static final int GRID = 64;
    /** 투명 칸 (cells 의 값) */
    public static final int CLEAR = 0;

    /** 한 칸에서 가장 많은 색이 이 비율 이상이면 한 색 칸 */
    static final double CELL_SHARE = 0.9;
    /** 그려진 칸 가운데 한 색이 아닌 칸이 이 비율 이하면 칸 그림 */
    static final double MAX_MIXED = 0.02;
    /** 색이 이보다 많으면 칸 그림이 아니다 (PixelSnap 은 16색 + 구멍 메운 흰색) */
    static final int MAX_PALETTE = 64;
    /** PixelSnap 은 이보다 작은 그림은 다시 찍지 않는다 */
    static final int MIN_SIDE = GRID * 4;
    static final int MAX_SIDE = 4096;

    private RetouchGrid() {}

    /**
     * 읽은 그림. cells: GRID*GRID, 줄 단위(y*GRID + x), 칸의 색(0xFFrrggbb) 또는 CLEAR.
     * palette: 처음 그림에 쓰인 색 (많이 쓰인 순). allowed: 고칠 수 있는 칸 (그려진 칸과 그 둘레 8방향 한 칸)
     */
    public record Grid(int width, int height, int[] cells, List<Integer> palette, boolean[] allowed) {

        public int paletteIndex(int cell) {
            return cell == CLEAR ? -1 : palette.indexOf(cell);
        }
    }

    /** 칸 그림이 아니거나 읽을 수 없으면 null */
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

    /**
     * 처음 그림에 고친 칸을 칠한 PNG. changes: 칸 번호(y*GRID + x) → 색(0xFFrrggbb) 또는 CLEAR.
     * 고치지 않은 칸의 점은 처음 그림 그대로 둔다
     */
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

    /** "#rrggbb" → 0xFFrrggbb, null(투명) → CLEAR. 모양이 틀리면 null */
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
