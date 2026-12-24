package com.tamagochi.tamagochi.service.storage;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

@Service
@Slf4j
public class PetThumbs {

    static final int CACHE_MAX = 500;
    static final int MAX_CHARS = 40_000;

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    private final Function<String, byte[]> fetch;
    private final Map<String, String> cache = Collections.synchronizedMap(new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > CACHE_MAX;
        }
    });
    private final Map<String, String> dotCache = Collections.synchronizedMap(new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > CACHE_MAX;
        }
    });

    @Autowired
    public PetThumbs() {
        this(PetThumbs::download);
    }

    PetThumbs(Function<String, byte[]> fetch) {
        this.fetch = fetch;
    }

    private static final String NO_DOT = "";

    public record Both(String thumb, String dot64) {}

    public Optional<String> of(String imageKey) {
        return Optional.ofNullable(both(imageKey).thumb());
    }

    public String dot64(String imageKey) {
        return both(imageKey).dot64();
    }

    public Both both(String imageKey) {
        String url = PetImageUrls.of(imageKey);
        if (url == null) return new Both(null, null);
        String thumb = cache.get(imageKey), dot = dotCache.get(imageKey);
        if (thumb != null && dot != null) return new Both(thumb, NO_DOT.equals(dot) ? null : dot);
        byte[] original = fetch.apply(url);
        boolean thumbKnown = thumb != null;
        if (thumb == null) {
            thumb = SpriteThumb.dataUrl(original);
            if (thumb == null || thumb.length() > MAX_CHARS) {
                log.warn("작은 그림을 만들지 못함 - key={}, 원본={}바이트, 결과={}자", imageKey, original == null ? 0 : original.length, thumb == null ? 0 : thumb.length());
                thumb = null;
            } else {
                cache.put(imageKey, thumb);
            }
        }
        if (dot == null) {
            dot = makeDot64(imageKey, original);
            if (dot != null) dotCache.put(imageKey, dot);
            else if (thumbKnown && original != null && original.length > 0) dotCache.put(imageKey, NO_DOT);
        }
        return new Both(thumb, dot);
    }

    static final int DOT = 64;

    private static String makeDot64(String imageKey, byte[] original) {
        try {
            if (original == null || original.length == 0) return null;
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(original));
            if (src == null) return null;
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            if (!ImageIO.write(snap64(src), "png", png)) return null;
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(png.toByteArray());
        } catch (Exception e) {
            log.warn("64칸 그림을 만들지 못함 - key={}", imageKey, e);
            return null;
        }
    }

    static BufferedImage snap64(BufferedImage src) {
        int w = src.getWidth(), h = src.getHeight();
        BufferedImage out = new BufferedImage(DOT, DOT, BufferedImage.TYPE_INT_ARGB);
        for (int gy = 0; gy < DOT; gy++) {
            int y0 = gy * h / DOT, y1 = Math.max(y0 + 1, (gy + 1) * h / DOT);
            for (int gx = 0; gx < DOT; gx++) {
                int x0 = gx * w / DOT, x1 = Math.max(x0 + 1, (gx + 1) * w / DOT);
                Map<Integer, Integer> counts = new HashMap<>();
                int total = 0, opaque = 0, best = 0, bestCount = 0;
                for (int y = y0; y < Math.min(y1, h); y++) {
                    for (int x = x0; x < Math.min(x1, w); x++) {
                        total++;
                        int p = src.getRGB(x, y);
                        if ((p >>> 24) < 128) continue;
                        opaque++;
                        int rgb = p | 0xFF000000;
                        int n = counts.merge(rgb, 1, Integer::sum);
                        if (n > bestCount) { bestCount = n; best = rgb; }
                    }
                }
                if (total > 0 && opaque * 2 >= total) out.setRGB(gx, gy, best);
            }
        }
        return out;
    }

    public static boolean blank(String dataUrl) {
        return SpriteThumb.blank(dataUrl);
    }

    private static byte[] download(String url) {
        try {
            HttpResponse<byte[]> res = HTTP.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(4)).build(),
                    HttpResponse.BodyHandlers.ofByteArray());
            return res.statusCode() == 200 ? res.body() : null;
        } catch (Exception e) {
            return null;
        }
    }
}
