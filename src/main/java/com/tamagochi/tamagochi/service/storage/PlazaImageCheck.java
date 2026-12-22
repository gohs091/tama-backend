package com.tamagochi.tamagochi.service.storage;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.ByteArrayInputStream;
import java.util.Base64;
import java.util.Iterator;
import java.util.Locale;

public final class PlazaImageCheck {
    public static final int MAX_SIDE = 1024;

    private static final String[][] KINDS = {
            {"data:image/png;base64,", "png"},
            {"data:image/jpeg;base64,", "jpeg"},
            {"data:image/webp;base64,", "webp"}};

    private PlazaImageCheck() {
    }

    public static boolean accepts(String dataUrl) {
        if (dataUrl == null) return false;
        String prefix = null, kind = null;
        for (String[] k : KINDS) if (dataUrl.startsWith(k[0])) { prefix = k[0]; kind = k[1]; break; }
        if (prefix == null) return false;
        try {
            byte[] bytes = Base64.getDecoder().decode(dataUrl.substring(prefix.length()));
            if (bytes.length == 0) return false;
            try (ImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
                Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
                if (!readers.hasNext()) return false;
                ImageReader reader = readers.next();
                try {
                    if (!sameKind(kind, reader.getFormatName())) return false;
                    reader.setInput(in, true, true);
                    int w = reader.getWidth(0), h = reader.getHeight(0);
                    return w > 0 && h > 0 && w <= MAX_SIDE && h <= MAX_SIDE;
                } finally {
                    reader.dispose();
                }
            }
        } catch (Exception | LinkageError e) {
            return false;
        }
    }

    private static boolean sameKind(String kind, String formatName) {
        String f = formatName == null ? "" : formatName.toLowerCase(Locale.ROOT);
        return kind.equals("jpeg") ? (f.equals("jpeg") || f.equals("jpg")) : kind.equals(f);
    }
}
