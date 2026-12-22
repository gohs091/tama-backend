package com.tamagochi.tamagochi.service.character;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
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
import java.util.Base64;
import java.util.Map;

@Service
@Slf4j
public class PixelLabSleepService {
    static final int GRID = PixelSnap.GRID;
    static final int CANVAS = 112, PAD_X = 24, PAD_TOP = 40;
    static final String ACTION = "finds its sleeping spot and settles in comfortably where it stands, then closes its eyes and falls fast asleep, " +
            "staying whole and still, breathing gently";
    static final int FOREIGN_COLOR = 48;
    static final double STRAY_SHARE = 0.02;
    static final int MIN_STRAY_LIMIT = 8;
    static final int FRAMES = 8;
    static final int OUTPUT_MAX = 1024;
    private static final int VISIBLE = 128;

    private final ObjectMapper objectMapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    @Value("${pixellab.api-key:}")
    private String apiKey;

    @Value("${pixellab.base-url:https://api.pixellab.ai/v2}")
    private String baseUrl = "https://api.pixellab.ai/v2";

    @Value("${image.sleep-provider:pixellab}")
    private String provider = "pixellab";

    @Value("${pixellab.wait-seconds:140}")
    private int waitSeconds = 140;

    public PixelLabSleepService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public boolean enabled() {
        return "pixellab".equalsIgnoreCase(provider) && apiKey != null && !apiKey.isBlank();
    }

    public byte[] sleep(byte[] sprite) {
        if (!enabled()) return null;
        try {
            byte[] first = toFirstFrame(sprite);
            if (first == null) return null;
            JsonNode started = post("/animate-with-text-v3", Map.of(
                    "first_frame", Map.of("type", "base64", "base64", Base64.getEncoder().encodeToString(first), "format", "png"),
                    "action", ACTION, "frame_count", FRAMES, "no_background", true));
            String jobId = started.path("background_job_id").asText("");
            if (jobId.isEmpty()) {
                log.warn("PixelLab 자는 모습: 작업 번호를 받지 못함");
                return null;
            }
            long deadline = System.currentTimeMillis() + waitSeconds * 1000L;
            while (System.currentTimeMillis() < deadline) {
                Thread.sleep(4000);
                JsonNode job = get("/background-jobs/" + jobId);
                String status = job.path("status").asText("");
                if ("failed".equals(status)) {
                    log.warn("PixelLab 자는 모습 실패 - job: {}", jobId);
                    return null;
                }
                if (!"completed".equals(status)) continue;
                JsonNode images = job.path("last_response").path("images");
                if (!images.isArray() || images.isEmpty()) return null;
                byte[] last = Base64.getDecoder().decode(images.get(images.size() - 1).path("base64").asText(""));
                byte[] fitted = fit(dropStrayPieces(last, first));
                if (fitted != null) log.info("PixelLab 자는 모습 완료 - job: {}, {}장", jobId, images.size());
                return fitted;
            }
            log.warn("PixelLab 자는 모습이 {}초 안에 오지 않음 - job: {}", waitSeconds, jobId);
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            log.warn("PixelLab 자는 모습 실패: {}", e.getMessage());
            return null;
        }
    }

    static byte[] toFirstFrame(byte[] sprite) {
        try {
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(sprite));
            if (src == null) return null;
            int w = src.getWidth(), h = src.getHeight();
            boolean alpha = src.getColorModel().hasAlpha();
            BufferedImage out = new BufferedImage(CANVAS, CANVAS, BufferedImage.TYPE_INT_ARGB);
            boolean any = false;
            for (int gy = 0; gy < GRID; gy++) {
                for (int gx = 0; gx < GRID; gx++) {
                    int p = src.getRGB(Math.min(w - 1, (int) ((gx + 0.5) * w / GRID)), Math.min(h - 1, (int) ((gy + 0.5) * h / GRID)));
                    if (alpha && (p >>> 24) < VISIBLE) continue;
                    out.setRGB(gx + PAD_X, gy + PAD_TOP, 0xFF000000 | p);
                    any = true;
                }
            }
            return any ? png(out) : null;
        } catch (Exception e) {
            return null;
        }
    }

    static byte[] dropStrayPieces(byte[] frame, byte[] original) {
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(frame));
            BufferedImage ref = ImageIO.read(new ByteArrayInputStream(original));
            if (img == null || ref == null) return frame;
            java.util.Set<Integer> colors = new java.util.HashSet<>();
            for (int y = 0; y < ref.getHeight(); y++) {
                for (int x = 0; x < ref.getWidth(); x++) {
                    int p = ref.getRGB(x, y);
                    if ((p >>> 24) >= VISIBLE) colors.add(p & 0xFFFFFF);
                }
            }
            int w = img.getWidth(), h = img.getHeight();
            int[] px = img.getRGB(0, 0, w, h, null, 0, w);
            int[] label = new int[w * h];
            java.util.List<int[]> pieces = new java.util.ArrayList<>();
            int[] stack = new int[w * h];
            for (int start = 0; start < px.length; start++) {
                if (label[start] != 0 || (px[start] >>> 24) < VISIBLE) continue;
                int id = pieces.size() + 1, top = 0;
                int[] sum = new int[4];
                stack[top++] = start;
                label[start] = id;
                while (top > 0) {
                    int i = stack[--top], x = i % w, y = i / w;
                    sum[0]++; sum[1] += (px[i] >> 16) & 255; sum[2] += (px[i] >> 8) & 255; sum[3] += px[i] & 255;
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dx = -1; dx <= 1; dx++) {
                            int nx = x + dx, ny = y + dy;
                            if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
                            int n = ny * w + nx;
                            if (label[n] != 0 || (px[n] >>> 24) < VISIBLE) continue;
                            label[n] = id;
                            stack[top++] = n;
                        }
                    }
                }
                pieces.add(sum);
            }
            if (pieces.size() < 2) return frame;
            int body = 0;
            for (int[] p : pieces) body = Math.max(body, p[0]);
            int limit = Math.max(MIN_STRAY_LIMIT, (int) (body * STRAY_SHARE));
            boolean[] drop = new boolean[pieces.size() + 1];
            boolean any = false;
            for (int i = 0; i < pieces.size(); i++) {
                int[] p = pieces.get(i);
                if (p[0] == body || p[0] > limit) continue;
                int r = p[1] / p[0], g = p[2] / p[0], b = p[3] / p[0];
                boolean foreign = true;
                for (int c : colors) {
                    int dr = r - ((c >> 16) & 255), dg = g - ((c >> 8) & 255), db = b - (c & 255);
                    if (dr * dr + dg * dg + db * db <= FOREIGN_COLOR * FOREIGN_COLOR) { foreign = false; break; }
                }
                if (foreign) { drop[i + 1] = true; any = true; }
            }
            if (!any) return frame;
            for (int i = 0; i < px.length; i++) if (drop[label[i]]) px[i] = 0;
            BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            out.setRGB(0, 0, w, h, px, 0, w);
            return png(out);
        } catch (Exception e) {
            return frame;
        }
    }

    static byte[] fit(byte[] frame) {
        try {
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(frame));
            if (src == null) return null;
            int w = src.getWidth(), h = src.getHeight();
            int left = w, right = -1, top = h, bottom = -1;
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    if ((src.getRGB(x, y) >>> 24) < VISIBLE) continue;
                    left = Math.min(left, x); right = Math.max(right, x);
                    top = Math.min(top, y); bottom = Math.max(bottom, y);
                }
            }
            if (right < 0) return null;
            double k = (double) w / CANVAS;
            int winX = (int) Math.round(PAD_X * k), winY = (int) Math.round(PAD_TOP * k), win = (int) Math.round(GRID * k);
            int floor = Math.max(winY + win, bottom + 1);
            int side = Math.max(win, Math.max(right - left + 1 + 2, floor - top + 1));
            boolean inside = left >= winX && right < winX + win && top >= winY && bottom < winY + win;
            int x0 = inside ? winX : (left + right + 1) / 2 - side / 2;
            int y0 = floor - side;
            int scale = Math.max(1, OUTPUT_MAX / side);
            BufferedImage out = new BufferedImage(side * scale, side * scale, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < side; y++) {
                for (int x = 0; x < side; x++) {
                    int sx = x0 + x, sy = y0 + y;
                    if (sx < 0 || sy < 0 || sx >= w || sy >= h) continue;
                    int p = src.getRGB(sx, sy);
                    if ((p >>> 24) < VISIBLE) continue;
                    int c = 0xFF000000 | p;
                    for (int dy = 0; dy < scale; dy++) for (int dx = 0; dx < scale; dx++) out.setRGB(x * scale + dx, y * scale + dy, c);
                }
            }
            return png(out);
        } catch (Exception e) {
            return null;
        }
    }

    private static byte[] png(BufferedImage img) throws java.io.IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", bos);
        return bos.toByteArray();
    }

    private JsonNode post(String path, Object body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .timeout(Duration.ofSeconds(60))
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                .build();
        return read(path, http.send(request, HttpResponse.BodyHandlers.ofString()));
    }

    private JsonNode get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .timeout(Duration.ofSeconds(30))
                .header("Authorization", "Bearer " + apiKey)
                .GET()
                .build();
        return read(path, http.send(request, HttpResponse.BodyHandlers.ofString()));
    }

    private JsonNode read(String path, HttpResponse<String> response) throws Exception {
        if (response.statusCode() / 100 != 2) {
            String body = response.body() == null ? "" : response.body();
            throw new IllegalStateException(path + " " + response.statusCode() + " " + body.substring(0, Math.min(200, body.length())));
        }
        return objectMapper.readTree(response.body());
    }
}
