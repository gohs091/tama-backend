package com.tamagochi.tamagochi.service.owndoodle;

import com.tamagochi.tamagochi.domain.owndoodle.OwnDoodle;
import com.tamagochi.tamagochi.service.character.ImageGenerationService;
import com.tamagochi.tamagochi.service.storage.PetImage;
import com.tamagochi.tamagochi.service.storage.PetImageFetcher;
import com.tamagochi.tamagochi.service.storage.PetImageStore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Slf4j
@Component
@ConditionalOnProperty(name = "tamagotchi.own-doodle.enabled", havingValue = "true")
public class ImageOwnDoodlePainter implements OwnDoodlePainter {
    static final int THUMB_SIZE = 512;

    private final ImageGenerationService images;
    private final PetImageStore store;
    private final PetImageFetcher fetcher;
    private final OwnDoodleService service;
    private final ExecutorService extras = Executors.newFixedThreadPool(3, r -> {
        Thread t = new Thread(r, "own-doodle-extra");
        t.setDaemon(true);
        return t;
    });

    public ImageOwnDoodlePainter(ImageGenerationService images, PetImageStore store, PetImageFetcher fetcher, @Lazy OwnDoodleService service) {
        this.images = images;
        this.store = store;
        this.fetcher = fetcher;
        this.service = service;
    }

    @Override
    public boolean ready() {
        return store.enabled() && images.ownDoodleReady();
    }

    @Override
    public String read(PetImage sketch) {
        return images.ownRead(sketch.bytes(), sketch.contentType());
    }

    @Override
    public com.tamagochi.tamagochi.service.character.PhotoSubject readPhoto(PetImage photo) {
        return images.ownPhotoRead(photo.bytes(), photo.contentType());
    }

    @Async("imageExecutor")
    @Override
    public void paint(String doodlePublicId) {
        try {
            paintNow(doodlePublicId);
        } catch (CompletionException e) {
            fail(doodlePublicId, e.getCause() == null ? e : e.getCause());
        } catch (Exception e) {
            fail(doodlePublicId, e);
        }
    }

    private void fail(String id, Throwable e) {
        log.error("나만의 끄적이 - 그리다 멈춤: doodle={}", id, e);
        service.failed(id, e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
    }

    void paintNow(String id) {
        OwnDoodleViews.Job job = service.job(id).orElse(null);
        if (job == null) return;
        PetImage sketch = job.photo() ? (job.sketchData() == null ? null : PetImage.fromBase64(job.sketchData()))
                : job.sketchKey() != null ? fetched(job.sketchKey(), "밑그림") : PetImage.fromBase64(job.sketchData());
        Map<String, byte[]> sides = new HashMap<>();
        List<CompletableFuture<Void>> waiting = new ArrayList<>();
        for (String stage : OwnDoodle.STAGES) {
            boolean back = job.missing().contains(stage + "-back"), thumb = job.missing().contains(stage + "-thumb");
            boolean nextNeedsIt = !"adult".equals(stage) && job.missing().contains(OwnDoodle.STAGES.get(OwnDoodle.STAGES.indexOf(stage) + 1));
            byte[] side;
            if (job.missing().contains(stage)) {
                side = images.withOwnHint(job.kind(), () -> switch (stage) {
                    case "baby" -> {
                        if (job.photo() && sketch == null) throw new IllegalStateException("사진이 없어요.");
                        ImageGenerationService.OwnImage baby = job.photo() ? images.ownPhotoBaby(sketch.bytes(), sketch.contentType())
                                : images.ownBaby(sketch.bytes(), sketch.contentType(), job.faction());
                        if (job.kind() == null) service.named(id, baby.kind());
                        yield baby.png();
                    }
                    case "child" -> job.photo() ? images.ownChild(sides.get("baby"), "image/png", sides.get("baby"), job.faction())
                            : images.ownChild(sketch.bytes(), sketch.contentType(), sides.get("baby"), job.faction());
                    default -> job.photo() ? images.ownAdult(sides.get("child"), "image/png", sides.get("child"))
                            : images.ownAdult(sketch.bytes(), sketch.contentType(), sides.get("child"));
                });
                keep(id, stage, side, images.ownFacing(side));
                if (job.photo() && "baby".equals(stage)) service.forgetPhoto(id);
            } else if (back || thumb || nextNeedsIt) {
                side = fetched(job.have().get(stage), stage).bytes();
            } else {
                continue;
            }
            sides.put(stage, side);
            if (back) waiting.add(CompletableFuture.runAsync(() -> keep(id, stage + "-back", images.ownRedraw(side, OwnDoodlePrompts.back(stage), true), null), extras));
            if (thumb) waiting.add(CompletableFuture.runAsync(() -> keep(id, stage + "-thumb", shrink(images.ownRedraw(side, OwnDoodlePrompts.thumb(stage), false), THUMB_SIZE), null), extras));
        }
        CompletableFuture.allOf(waiting.toArray(CompletableFuture[]::new)).join();
        service.finished(id);
    }

    private synchronized void keep(String id, String slot, byte[] png, String facing) {
        String key = store.put(id, slot, new PetImage(png, "image/png", "png"));
        service.painted(id, slot, key, facing);
        log.info("나만의 끄적이 - 한 장 올림: doodle={}, {} ({}바이트)", id, slot, png.length);
    }

    private PetImage fetched(String key, String what) {
        byte[] bytes = key == null ? null : fetcher.fetch(key);
        if (bytes == null || bytes.length == 0) throw new IllegalStateException(what + " 그림을 받아 오지 못했어요.");
        boolean png = key.endsWith(".png");
        return new PetImage(bytes, png ? "image/png" : "image/jpeg", png ? "png" : "jpg");
    }

    public static byte[] shrink(byte[] png, int size) {
        try {
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(png));
            if (src == null || Math.max(src.getWidth(), src.getHeight()) <= size) return png;
            double k = size / (double) Math.max(src.getWidth(), src.getHeight());
            int w = Math.max(1, (int) Math.round(src.getWidth() * k)), h = Math.max(1, (int) Math.round(src.getHeight() * k));
            BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = out.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(src, 0, 0, w, h, null);
            g.dispose();
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            ImageIO.write(out, "png", bytes);
            return bytes.toByteArray();
        } catch (Exception e) {
            return png;
        }
    }
}
