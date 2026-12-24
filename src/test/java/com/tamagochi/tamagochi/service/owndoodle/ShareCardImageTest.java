package com.tamagochi.tamagochi.service.owndoodle;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ShareCardImageTest {
    private static byte[] sprite(int size, int inset, Color color) throws Exception {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setColor(color);
        g.fillRect(inset, inset, size - inset * 2, size - inset * 2);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    @Test
    void 카드는_1200x630_이고_가운데에_끄적이가_크게_놓인다() throws Exception {
        BufferedImage card = ImageIO.read(new ByteArrayInputStream(ShareCardImage.compose(sprite(64, 16, new Color(0x3366CC)))));
        assertEquals(1200, card.getWidth());
        assertEquals(630, card.getHeight());
        assertEquals(0xFFF8F0, card.getRGB(4, 4) & 0xFFFFFF);
        assertEquals(0x3366CC, card.getRGB(600, 320) & 0xFFFFFF);
        assertEquals(0x3366CC, card.getRGB(600, 630 - 86 - 2) & 0xFFFFFF);
        assertNotEquals(0x3366CC, card.getRGB(600, 630 - 40) & 0xFFFFFF);
    }

    @Test
    void 칸보다_큰_그림은_줄여서_넣는다() throws Exception {
        BufferedImage card = ImageIO.read(new ByteArrayInputStream(ShareCardImage.compose(sprite(1024, 0, new Color(0xCC3366)))));
        assertEquals(0xCC3366, card.getRGB(600, 320) & 0xFFFFFF);
        assertEquals(0xFFF8F0, card.getRGB(600 - 300, 320) & 0xFFFFFF);
    }

    @Test
    void 그림이_아니면_던진다() {
        assertThrows(IllegalArgumentException.class, () -> ShareCardImage.compose(new byte[] { 1, 2, 3 }));
    }
}
