package com.tamagochi.tamagochi.service.character;

import java.util.HashMap;
import java.util.Map;

/**
 * 맨 바깥 테두리를 한 칸으로 고른다 (2026-12-07 주인: "안쪽 내용물은 2선짜리를 쓸 수 있는데 최외곽 검은 라인 도트는 한 칸씩으로 통일되어야지").
 * 그림 모델은 그림마다 테두리를 한 칸으로도, 두 칸으로도 그려서 끄적이마다 선 굵기가 달랐다 (토끼 낙서 1칸 · 호랑이 낙서 2칸).
 * 격자에 찍은 뒤(PixelSnap)의 칸들을 받아 그 자리에서 고친다. 안쪽 그림(줄무늬 · 눈 · 입)은 손대지 않는다:
 * <ol>
 *   <li>투명과 맞닿은 칸을 전부 테두리 색으로 칠한다 (끊긴 곳이 이어진다)</li>
 *   <li>그 칸에서 안쪽으로 이어지는 어두운 칸이 한두 칸이고 그 뒤가 몸 색이면, 겹쳐 그린 테두리다: 몸 색으로 메운다.
 *       세 칸 넘게 이어지면 테두리에 닿은 안쪽 그림(줄무늬 등)이라 그대로 둔다</li>
 * </ol>
 * 테두리가 어둡지 않은 그림(가장자리에 어두운 칸이 거의 없다)은 손대지 않는다.
 */
final class OuterOutline {

    /** 어두운 칸: r + g + b 가 이보다 작다 */
    static final int DARK = 200;
    /** 가장자리 칸 가운데 어두운 칸이 이 비율은 돼야 "테두리가 있는 그림"으로 본다 */
    static final double MIN_DARK_EDGE = 0.4;
    /** 겹친 테두리로 보는 가장 긴 길이 (칸) */
    static final int MAX_EXTRA = 2;
    /** 걷어 내기를 되풀이하는 횟수 */
    static final int PASSES = 3;

    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private OuterOutline() {}

    /** cells: n × n 칸의 ARGB (0 = 투명). 그 자리에서 고친다. 고친 칸 수를 돌려준다 (손대지 않았으면 0) */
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
        // 몇 번 되풀이한다: 모서리의 겹친 칸은 옆 칸들이 먼저 걷혀야 "뒤가 몸 색"이 된다
        for (int pass = 0; pass < PASSES; pass++) {
            int[] before = cells.clone();
            int peeled = 0;
            for (int y = 0; y < n; y++) {
                for (int x = 0; x < n; x++) {
                    if (!contour[y * n + x]) continue;
                    for (int[] d : DIRS) {
                        if (at(before, n, x - d[0], y - d[1]) != 0) continue;   // 이 방향의 바깥쪽이 투명일 때, 반대쪽(안쪽)으로 들어가 본다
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
