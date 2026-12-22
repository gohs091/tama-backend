package com.tamagochi.tamagochi.service.storage;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Base64;

final class SpriteThumb {
    static final int SIZE = 128;
    static final int VISIBLE = 128;
    static final int FAINT = 16;
    static final int MIN_POINTS = 12;

    private SpriteThumb() {
    }

    static final int MAX_CHECK_SIDE = 512;

    static boolean blank(String dataUrl) {
        if (dataUrl == null) return false;
        int comma = dataUrl.indexOf(',');
        if (comma < 0) return false;
        try {
            byte[] bytes = Base64.getMimeDecoder().decode(dataUrl.substring(comma + 1));
            try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
                var readers = ImageIO.getImageReaders(in);
                if (!readers.hasNext()) return false;
                ImageReader reader = readers.next();
                try {
                    reader.setInput(in);
                    if (reader.getWidth(0) > MAX_CHECK_SIDE || reader.getHeight(0) > MAX_CHECK_SIDE) return false;
                    BufferedImage image = reader.read(0);
                    int drawn = 0;
                    for (int y = 0; y < image.getHeight(); y++) {
                        for (int x = 0; x < image.getWidth(); x++) {
                            if ((image.getRGB(x, y) >>> 24) >= FAINT && ++drawn >= MIN_POINTS) return false;
                        }
                    }
                    return true;
                } finally {
                    reader.dispose();
                }
            }
        } catch (Exception e) {
            return false;
        }
    }

    static String dataUrl(byte[] image) {
        if (image == null || image.length == 0) return null;
        try {
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(image));
            if (src == null) return null;
            int w = src.getWidth(), h = src.getHeight();
            double k = Math.min(1.0, (double) SIZE / Math.max(w, h));
            int tw = Math.max(1, (int) Math.round(w * k)), th = Math.max(1, (int) Math.round(h * k));
            int[] px = new int[tw * th];
            int solid = 0, faint = 0;
            for (int y = 0; y < th; y++) {
                int sy = Math.min(h - 1, (int) ((y + 0.5) * h / th));
                for (int x = 0; x < tw; x++) {
                    int sx = Math.min(w - 1, (int) ((x + 0.5) * w / tw));
                    int argb = src.getRGB(sx, sy);
                    px[y * tw + x] = argb;
                    int a = argb >>> 24;
                    if (a >= VISIBLE) solid++;
                    else if (a >= FAINT) faint++;
                }
            }
            if (solid + faint < MIN_POINTS) return null;
            boolean translucent = faint > solid;
            BufferedImage out = new BufferedImage(tw, th, BufferedImage.TYPE_INT_ARGB);
            for (int i = 0; i < px.length; i++) {
                int a = px[i] >>> 24;
                out.setRGB(i % tw, i / tw, translucent ? (a < FAINT ? 0 : px[i]) : (a < VISIBLE ? 0 : px[i] | 0xFF000000));
            }
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            if (!ImageIO.write(out, "png", png)) return null;
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(png.toByteArray());
        } catch (Exception e) {
            return null;
        }
    }
}
