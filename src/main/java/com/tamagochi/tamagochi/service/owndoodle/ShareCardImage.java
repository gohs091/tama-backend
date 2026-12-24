package com.tamagochi.tamagochi.service.owndoodle;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

final class ShareCardImage {

    static final int W = 1200, H = 630;
    private static final int BOX = 460;
    private static final Color PAPER = new Color(0xFFF8F0), DOT = new Color(0xEADFD3), SHADOW = new Color(0xE6D8C6);

    private ShareCardImage() {}

    static byte[] compose(byte[] sidePng) {
        BufferedImage pet;
        try {
            pet = ImageIO.read(new ByteArrayInputStream(sidePng));
        } catch (Exception e) {
            pet = null;
        }
        if (pet == null) throw new IllegalArgumentException("그림을 읽지 못했어요.");
        pet = trim(pet);

        BufferedImage out = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setColor(PAPER);
        g.fillRect(0, 0, W, H);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(DOT);
        for (int y = 18; y < H; y += 36) for (int x = 18; x < W; x += 36) g.fillOval(x - 2, y - 2, 5, 5);

        int longer = Math.max(pet.getWidth(), pet.getHeight());
        double k = longer <= BOX ? Math.max(1, BOX / longer) : BOX / (double) longer;
        int w = Math.max(1, (int) Math.round(pet.getWidth() * k)), h = Math.max(1, (int) Math.round(pet.getHeight() * k));
        int floor = H - 86;
        g.setColor(SHADOW);
        g.fillOval(W / 2 - (int) (w * 0.42), floor - 22, (int) (w * 0.84), 44);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, k >= 1 ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR : RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(pet, (W - w) / 2, floor - h, w, h, null);
        g.dispose();

        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            ImageIO.write(out, "png", bytes);
            return bytes.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("카드를 만들지 못했어요.", e);
        }
    }

    private static BufferedImage trim(BufferedImage src) {
        if (!src.getColorModel().hasAlpha()) return src;
        int x0 = src.getWidth(), y0 = src.getHeight(), x1 = -1, y1 = -1;
        for (int y = 0; y < src.getHeight(); y++) {
            for (int x = 0; x < src.getWidth(); x++) {
                if ((src.getRGB(x, y) >>> 24) > 16) {
                    if (x < x0) x0 = x;
                    if (x > x1) x1 = x;
                    if (y < y0) y0 = y;
                    if (y > y1) y1 = y;
                }
            }
        }
        return x1 < 0 ? src : src.getSubimage(x0, y0, x1 - x0 + 1, y1 - y0 + 1);
    }
}
