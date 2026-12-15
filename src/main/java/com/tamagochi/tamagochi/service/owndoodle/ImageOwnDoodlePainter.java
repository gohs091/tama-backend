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

/**
 * 나만의 끄적이를 그린다. 옆모습은 앞 단계의 그림을 보고 그리니 차례로(낙서 → 스케치 → 완성작),
 * 뒷모습 · 큰 그림은 그 단계의 옆모습만 있으면 되니 옆에서 따로 그린다.
 * 한 장을 올릴 때마다 보관함에 적어서, 그리다 멈춰도 다시 그릴 때 이어 그린다 (없는 것만 그린다).
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "tamagotchi.own-doodle.enabled", havingValue = "true")
public class ImageOwnDoodlePainter implements OwnDoodlePainter {

    /** 큰 그림의 한 변 (스타팅의 큰 그림과 같다) */
    static final int THUMB_SIZE = 512;

    private final ImageGenerationService images;
    private final PetImageStore store;
    private final PetImageFetcher fetcher;
    private final OwnDoodleService service;
    /** 뒷모습 · 큰 그림을 그리는 손 (한 끄적이에 여섯 장) */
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

    /** 없는 그림을 다 그린다 (부른 스레드에서. 테스트는 이것을 바로 부른다) */
    void paintNow(String id) {
        OwnDoodleViews.Job job = service.job(id).orElse(null);
        if (job == null) return;
        // 사진으로 만든 끄적이: 사진은 낙서를 그릴 때만 쓰고(그리고 나면 지운다), 그 뒤 단계의 "밑그림" 자리에는 앞 단계의 그림을 넣는다
        PetImage sketch = job.photo() ? (job.sketchData() == null ? null : PetImage.fromBase64(job.sketchData()))
                : job.sketchKey() != null ? fetched(job.sketchKey(), "밑그림") : PetImage.fromBase64(job.sketchData());
        Map<String, byte[]> sides = new HashMap<>();
        List<CompletableFuture<Void>> waiting = new ArrayList<>();
        for (String stage : OwnDoodle.STAGES) {
            boolean back = job.missing().contains(stage + "-back"), thumb = job.missing().contains(stage + "-thumb");
            boolean nextNeedsIt = !"adult".equals(stage) && job.missing().contains(OwnDoodle.STAGES.get(OwnDoodle.STAGES.indexOf(stage) + 1));
            byte[] side;
            if (job.missing().contains(stage)) {
                // job.kind(): 그린 사람이 결제 전에 확인 · 고친 이름. 그림 분석이 그 말을 믿는다 (강아지를 거북이로 읽지 않게)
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
                if (job.photo() && "baby".equals(stage)) service.forgetPhoto(id);   // 낙서를 올렸다: 원본 사진은 이제 필요 없다
            } else if (back || thumb || nextNeedsIt) {
                side = fetched(job.have().get(stage), stage).bytes();   // 이미 그린 옆모습: 다음 단계 · 뒷모습 · 큰 그림의 참고로만 쓴다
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

    /** 그림 한 장을 올리고 보관함에 적는다. 여러 손이 같이 적으니 한 번에 하나씩 */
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

    /** 한 변이 size 를 넘으면 줄인다 (투명 배경 그대로). 읽지 못하면 받은 그대로 */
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
