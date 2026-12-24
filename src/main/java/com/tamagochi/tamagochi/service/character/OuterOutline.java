package com.tamagochi.tamagochi.service.character;

import java.util.HashMap;
import java.util.Map;

final class OuterOutline {
    static final int DARK = 200;
    static final double MIN_DARK_EDGE = 0.4;
    static final int MAX_EXTRA = 2;
    static final int PASSES = 3;

    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private OuterOutline() {}

    static int oneCell(int[] cells, int n) {
        boolean[] contour = new boolean[n * n];
        Map<Integer, Integer> edgeDark = new HashMap<>();
        int edges = 0, darkEdges = 0;
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                int c = cells[y * n + x];
                if (c == 0 || !touchesClear(cells, n, x, y)) continue;
                contour[y * n + x] = true;
                edges++;
                if (dark(c)) { darkEdges++; edgeDark.merge(c, 1, Integer::sum); }
            }
        }
        if (edges == 0 || darkEdges < edges * MIN_DARK_EDGE) return 0;
        int ink = edgeDark.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();

        int changed = 0;
        for (int i = 0; i < n * n; i++) {
            if (contour[i] && cells[i] != ink) { cells[i] = ink; changed++; }
        }
        for (int pass = 0; pass < PASSES; pass++) {
            int[] before = cells.clone();
            int peeled = 0;
            for (int y = 0; y < n; y++) {
                for (int x = 0; x < n; x++) {
                    if (!contour[y * n + x]) continue;
                    for (int[] d : DIRS) {
                        if (at(before, n, x - d[0], y - d[1]) != 0) continue;
                        int len = 0, X = x + d[0], Y = y + d[1];
                        while (len <= MAX_EXTRA && inside(n, X, Y) && !contour[Y * n + X] && dark(before[Y * n + X])) { len++; X += d[0]; Y += d[1]; }
                        if (len == 0 || len > MAX_EXTRA || !inside(n, X, Y) || contour[Y * n + X]) continue;
                        int body = before[Y * n + X];
                        if (body == 0 || dark(body)) continue;
                        for (int k = 1; k <= len; k++) {
                            int i = (y + d[1] * k) * n + x + d[0] * k;
                            if (cells[i] != body) { cells[i] = body; peeled++; }
                        }
                    }
                }
            }
            changed += peeled;
            if (peeled == 0) break;
        }
        return changed;
    }

    static boolean dark(int argb) {
        return argb != 0 && ((argb >> 16) & 255) + ((argb >> 8) & 255) + (argb & 255) < DARK;
    }

    private static boolean inside(int n, int x, int y) {
        return x >= 0 && y >= 0 && x < n && y < n;
    }

    private static int at(int[] cells, int n, int x, int y) {
        return inside(n, x, y) ? cells[y * n + x] : 0;
    }

    private static boolean touchesClear(int[] cells, int n, int x, int y) {
        for (int[] d : DIRS) if (at(cells, n, x + d[0], y + d[1]) == 0) return true;
        return false;
    }
}
