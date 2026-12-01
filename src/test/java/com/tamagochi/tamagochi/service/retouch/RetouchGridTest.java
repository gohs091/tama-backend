package com.tamagochi.tamagochi.service.retouch;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RetouchGridTest {

    static final int BODY = 0xFF112233, EYE = 0xFFFFFFFF, LINE = 0xFF000000;

    /** 64칸 1024px 칸 그림: (20..43, 20..43) 몸, 테두리 한 줄은 검정, (25,25) · (30,25) 는 흰 눈 */
    static byte[] gridPng() {
        int[] cells = new int[64 * 64];
        for (int y = 20; y <= 43; y++) {
            for (int x = 20; x <= 43; x++) {
                cells[y * 64 + x] = (x == 20 || x == 43 || y == 20 || y == 43) ? LINE : BODY;
            }
        }
        cells[25 * 64 + 25] = EYE;
        cells[25 * 64 + 30] = EYE;
        return render(cells, 1024);
    }

    static byte[] render(int[] cells, int side) {
        BufferedImage img = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB);
        int cell = side / 64;
        for (int y = 0; y < side; y++) for (int x = 0; x < side; x++) img.setRGB(x, y, cells[(y / cell) * 64 + x / cell]);
        return png(img);
    }

    static byte[] png(BufferedImage img) {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            ImageIO.write(img, "png", bos);
            return bos.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** 칸이 없는 매끈한 그림 (예전 그림처럼 점마다 색이 다르다) */
    static byte[] smoothPng() {
        BufferedImage img = new BufferedImage(1024, 1024, BufferedImage.TYPE_INT_ARGB);
        for (int y = 200; y < 800; y++) for (int x = 200; x < 800; x++) img.setRGB(x, y, 0xFF000000 | ((x & 255) << 16) | ((y & 255) << 8) | ((x + y) & 255));
        return png(img);
    }

    static int pixel(byte[] png, int x, int y) throws Exception {
        return ImageIO.read(new ByteArrayInputStream(png)).getRGB(x, y);
    }

    @Test
    @DisplayName("칸 그림을 읽는다: 칸 색 · 쓰인 색(많은 순) · 고칠 수 있는 칸(그려진 칸 + 둘레 한 칸)")
    void reads() {
        RetouchGrid.Grid g = RetouchGrid.read(gridPng());
        assertThat(g).isNotNull();
        assertThat(g.width()).isEqualTo(1024);
        assertThat(g.palette()).containsExactly(BODY, LINE, EYE);
        assertThat(g.cells()[25 * 64 + 25]).isEqualTo(EYE);
        assertThat(g.cells()[0]).isEqualTo(RetouchGrid.CLEAR);
        assertThat(g.paletteIndex(RetouchGrid.CLEAR)).isEqualTo(-1);
        assertThat(g.allowed()[30 * 64 + 30]).isTrue();    // 몸 안
        assertThat(g.allowed()[19 * 64 + 19]).isTrue();    // 테두리 대각선 바로 옆
        assertThat(g.allowed()[18 * 64 + 30]).isFalse();   // 두 칸 떨어짐
        assertThat(g.allowed()[0]).isFalse();
    }

    @Test
    @DisplayName("512px 로 줄인 칸 그림도 64칸으로 읽는다")
    void readsSmallerSide() {
        RetouchGrid.Grid big = RetouchGrid.read(gridPng());
        RetouchGrid.Grid small = RetouchGrid.read(render(big.cells(), 512));
        assertThat(small).isNotNull();
        assertThat(small.cells()).isEqualTo(big.cells());
    }

    @Test
    @DisplayName("칸이 없는 그림 · 너무 작은 그림 · 그림이 아닌 것 · 빈 그림은 고칠 수 없다")
    void rejects() {
        assertThat(RetouchGrid.read(smoothPng())).isNull();
        assertThat(RetouchGrid.read(png(new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB)))).isNull();
        assertThat(RetouchGrid.read(new byte[]{1, 2, 3})).isNull();
        assertThat(RetouchGrid.read(png(new BufferedImage(1024, 1024, BufferedImage.TYPE_INT_ARGB)))).isNull();
    }

    @Test
    @DisplayName("고친 칸의 점만 바뀌고 나머지 점은 처음 그림 그대로")
    void paints() throws Exception {
        byte[] original = gridPng();
        byte[] out = RetouchGrid.paint(original, Map.of(25 * 64 + 25, BODY, 30 * 64 + 30, RetouchGrid.CLEAR, 19 * 64 + 30, LINE));
        assertThat(pixel(out, 25 * 16 + 3, 25 * 16 + 15)).isEqualTo(BODY);     // 눈 → 몸 색
        assertThat(pixel(out, 30 * 16, 30 * 16) >>> 24).isZero();             // 투명
        assertThat(pixel(out, 30 * 16 + 8, 19 * 16 + 8)).isEqualTo(LINE);     // 둘레 칸에 테두리
        assertThat(pixel(out, 30 * 16 + 8, 25 * 16 + 8)).isEqualTo(EYE);      // 안 고친 눈
        assertThat(pixel(out, 0, 0)).isEqualTo(pixel(original, 0, 0));
        RetouchGrid.Grid again = RetouchGrid.read(out);
        assertThat(again).isNotNull();
        assertThat(again.cells()[25 * 64 + 25]).isEqualTo(BODY);
    }

    @Test
    @DisplayName("색 글자: #rrggbb(대소문자 무관) · null 은 투명 · 그 밖은 null")
    void colors() {
        assertThat(RetouchGrid.parseColor("#FFffFF")).isEqualTo(EYE);
        assertThat(RetouchGrid.parseColor(null)).isEqualTo(RetouchGrid.CLEAR);
        assertThat(RetouchGrid.parseColor("#fff")).isNull();
        assertThat(RetouchGrid.parseColor("red")).isNull();
        assertThat(RetouchGrid.hex(BODY)).isEqualTo("#112233");
        assertThat(RetouchGrid.hex(RetouchGrid.CLEAR)).isNull();
    }
}
