package com.tamagochi.tamagochi.service.character;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** 맨 바깥 테두리를 한 칸으로: 겹친 테두리는 걷고, 끊긴 곳은 잇고, 안쪽 그림은 그대로 */
class OuterOutlineTest {

    private static final int K = 0xFF2A1B22, B = 0xFFFFD9A8, R = 0xFFE5303F;   // 테두리 · 몸 · 빨간 무늬

    /** 글자 한 줄 = 그림 한 줄. '.' 투명 · 'k' 테두리 · 'b' 몸 · 'r' 무늬 */
    private static int[] grid(String... rows) {
        int n = rows.length;
        int[] cells = new int[n * n];
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) cells[y * n + x] = switch (rows[y].charAt(x)) { case 'k' -> K; case 'b' -> B; case 'r' -> R; default -> 0; };
        return cells;
    }

    private static String[] text(int[] cells, int n) {
        String[] rows = new String[n];
        for (int y = 0; y < n; y++) {
            StringBuilder s = new StringBuilder();
            for (int x = 0; x < n; x++) { int c = cells[y * n + x]; s.append(c == 0 ? '.' : c == K ? 'k' : c == B ? 'b' : 'r'); }
            rows[y] = s.toString();
        }
        return rows;
    }

    @Test
    @DisplayName("두 칸으로 그린 테두리는 바깥 한 칸만 남고, 안쪽 한 칸은 몸 색이 된다 (크기는 그대로)")
    void thinsDoubleOutline() {
        int[] cells = grid(
                "..........",
                ".kkkkkkkk.",
                ".kkkkkkkk.",
                ".kkbbbbkk.",
                ".kkbbbbkk.",
                ".kkbbbbkk.",
                ".kkbbbbkk.",
                ".kkkkkkkk.",
                ".kkkkkkkk.",
                "..........");
        assertThat(OuterOutline.oneCell(cells, 10)).isPositive();
        assertThat(text(cells, 10)).containsExactly(
                "..........",
                ".kkkkkkkk.",
                ".kbbbbbbk.",
                ".kbbbbbbk.",
                ".kbbbbbbk.",
                ".kbbbbbbk.",
                ".kbbbbbbk.",
                ".kbbbbbbk.",
                ".kkkkkkkk.",
                "..........");
    }

    @Test
    @DisplayName("이미 한 칸이면 그대로다. 테두리에 닿은 긴 줄무늬(안쪽 그림)도 그대로 둔다")
    void keepsSingleOutlineAndStripes() {
        String[] rows = {
                "..........",
                ".kkkkkkkk.",
                ".kbbbbbbk.",
                ".kkkkkbbk.",   // 왼쪽 테두리에서 안쪽으로 네 칸 이어진 줄무늬
                ".kbbbbbbk.",
                ".kbbrrbbk.",
                ".kbbbbbbk.",
                ".kbbbbbbk.",
                ".kkkkkkkk.",
                ".........."};
        int[] cells = grid(rows);
        assertThat(OuterOutline.oneCell(cells, 10)).isZero();
        assertThat(text(cells, 10)).containsExactly(rows);
    }

    @Test
    @DisplayName("테두리가 끊긴 곳(몸 색이 투명과 맞닿은 칸)은 테두리 색으로 잇는다")
    void closesGaps() {
        int[] cells = grid(
                "........",
                ".kkbkkk.",   // 위쪽이 한 칸 끊겼다
                ".kbbbbk.",
                ".kbbbbk.",
                ".kbbbbb.",   // 오른쪽이 한 칸 끊겼다
                ".kbbbbk.",
                ".kkkkkk.",
                "........");
        assertThat(OuterOutline.oneCell(cells, 8)).isEqualTo(2);
        assertThat(text(cells, 8)).containsExactly(
                "........",
                ".kkkkkk.",
                ".kbbbbk.",
                ".kbbbbk.",
                ".kbbbbk.",
                ".kbbbbk.",
                ".kkkkkk.",
                "........");
    }

    @Test
    @DisplayName("테두리가 어둡지 않은 그림 · 빈 그림은 손대지 않는다")
    void leavesOutlinelessSprites() {
        String[] rows = {"......", ".bbbb.", ".brrb.", ".brrb.", ".bbbb.", "......"};
        int[] cells = grid(rows);
        assertThat(OuterOutline.oneCell(cells, 6)).isZero();
        assertThat(text(cells, 6)).containsExactly(rows);
        assertThat(OuterOutline.oneCell(new int[16], 4)).isZero();
    }
}
