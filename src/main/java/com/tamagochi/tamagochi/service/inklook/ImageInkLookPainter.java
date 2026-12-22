package com.tamagochi.tamagochi.service.inklook;

import com.tamagochi.tamagochi.domain.land.LandCatalog;
import com.tamagochi.tamagochi.service.character.ImageGenerationService;
import com.tamagochi.tamagochi.service.owndoodle.ImageOwnDoodlePainter;
import com.tamagochi.tamagochi.service.owndoodle.OwnDoodlePrompts;
import com.tamagochi.tamagochi.service.storage.PetImage;
import com.tamagochi.tamagochi.service.storage.PetImageFetcher;
import com.tamagochi.tamagochi.service.storage.PetImageStore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Slf4j
@Component
@ConditionalOnProperty(name = "tamagotchi.own-doodle.enabled", havingValue = "true")
public class ImageInkLookPainter implements InkLookPainter {
    static final int THUMB_SIZE = 512;

    private final ImageGenerationService images;
    private final PetImageStore store;
    private final PetImageFetcher fetcher;
    private final InkLookService service;
    private final ExecutorService extras = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "ink-look-extra");
        t.setDaemon(true);
        return t;
    });

    public ImageInkLookPainter(ImageGenerationService images, PetImageStore store, PetImageFetcher fetcher, @Lazy InkLookService service) {
        this.images = images;
        this.store = store;
        this.fetcher = fetcher;
        this.service = service;
    }

    @Override
    public boolean ready() {
        return store.enabled() && images.ownDoodleReady();
    }

    @Async("imageExecutor")
    @Override
    public void paint(String lookPublicId) {
        try {
            paintNow(lookPublicId);
        } catch (CompletionException e) {
            fail(lookPublicId, e.getCause() == null ? e : e.getCause());
        } catch (Exception e) {
            fail(lookPublicId, e);
        }
    }

    private void fail(String id, Throwable e) {
        log.error("잉크 진화 - 그리다 멈춤: look={}", id, e);
        service.failed(id, e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
    }

    void paintNow(String id) {
        InkLookViews.Job job = service.job(id).orElse(null);
        if (job == null) return;
        String stage = job.stage();
        byte[] side;
        if (job.missing().contains("side")) {
            PetImage origin = load(job.originRef(), "처음"), base = load(job.baseRef(), "앞 단계");
            String theme = LandCatalog.singleInkTheme(job.inkId());
            side = images.withOwnHint(job.kind(), () -> "child".equals(stage)
                    ? images.ownChild(origin.bytes(), origin.contentType(), base.bytes(), job.faction(), theme)
                    : images.ownAdult(origin.bytes(), origin.contentType(), base.bytes(), theme));
            keep(id, stage, "side", side, images.ownFacing(side));
        } else {
            side = load(job.sideKey(), "옆모습").bytes();
        }
        byte[] ref = side;
        List<CompletableFuture<Void>> waiting = new ArrayList<>();
        if (job.missing().contains("back")) waiting.add(CompletableFuture.runAsync(() -> keep(id, stage, "back", images.ownRedraw(ref, OwnDoodlePrompts.back(stage), true), null), extras));
        if (job.missing().contains("thumb")) waiting.add(CompletableFuture.runAsync(() -> keep(id, stage, "thumb", ImageOwnDoodlePainter.shrink(images.ownRedraw(ref, OwnDoodlePrompts.thumb(stage), false), THUMB_SIZE), null), extras));
        CompletableFuture.allOf(waiting.toArray(CompletableFuture[]::new)).join();
        service.finished(id);
    }

    private synchronized void keep(String id, String stage, String slot, byte[] png, String facing) {
        String key = store.put(id, "side".equals(slot) ? stage : stage + "-" + slot, new PetImage(png, "image/png", "png"));
        service.painted(id, slot, key, facing);
        log.info("잉크 진화 - 한 장 올림: look={}, {} ({}바이트)", id, slot, png.length);
    }

    PetImage load(String ref, String what) {
        if (ref != null && ref.startsWith(InkLookService.RES)) return new PetImage(resource(ref.substring(InkLookService.RES.length())), "image/png", "png");
        byte[] bytes = ref == null ? null : fetcher.fetch(ref);
        if (bytes == null || bytes.length == 0) throw new IllegalStateException(what + " 그림을 받아 오지 못했어요.");
        boolean png = ref.endsWith(".png");
        return new PetImage(bytes, png ? "image/png" : "image/jpeg", png ? "png" : "jpg");
    }

    public static byte[] resource(String path) {
        try (var in = ImageInkLookPainter.class.getResourceAsStream("/" + path)) {
            if (in == null) throw new IllegalStateException("서버에 그 그림이 없어요: " + path);
            return in.readAllBytes();
        } catch (java.io.IOException e) {
            throw new IllegalStateException("서버의 그림을 읽지 못했어요: " + path, e);
        }
    }
}
