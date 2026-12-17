package com.tamagochi.tamagochi.service.owndoodle;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

/**
 * 자랑하기 미리보기 그림 (2026-12-17). 공유 주소를 카카오톡 · Threads 에 붙이면 보이는 한 장: 1200×630.
 * 전에는 누가 보내든 같은 그림(스타팅 고양이)이 떴다 → 보내는 사람의 끄적이가 보이게 한다.
 * 크림 종이(앱의 종이 바탕과 같은 색 · 점무늬) 위에 끄적이 옆모습을 크게 얹는다. 글자는 넣지 않는다: 서버에 한글 글꼴이 없을 수 있고, 말은 함께 보내는 글이 한다.
 * AI 를 부르지 않는다 (이미 그려 둔 옆모습을 옮겨 그릴 뿐이다).
 */
final class ShareCardImage {

    static final int W = 1200, H = 630;
    /** 끄적이가 들어갈 칸 (한 변) */
    private static final int BOX = 460;
    private static final Color PAPER = new Color(0xFFF8F0), DOT = new Color(0xEADFD3), SHADOW = new Color(0xE6D8C6);

    private ShareCardImage() {}

    /** 옆모습(png) → 카드(png). 읽지 못하는 그림이면 IllegalArgumentException */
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

        // 도트 그림은 정수 배로만 키운다 (칸이 뭉개지지 않게). 칸보다 큰 그림은 부드럽게 줄인다
        int longer = Math.max(pet.getWidth(), pet.getHeight());
        double k = longer <= BOX ? Math.max(1, BOX / longer) : BOX / (double) longer;
        int w = Math.max(1, (int) Math.round(pet.getWidth() * k)), h = Math.max(1, (int) Math.round(pet.getHeight() * k));
        int floor = H - 86;   // 발이 닿는 높이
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

    /** 둘레의 투명한 여백을 잘라 낸다 (끄적이가 칸을 꽉 채우고, 발이 바닥에 닿게). 다 투명하면 그대로 */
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
