package com.tamagochi.tamagochi.service.sticker;

import com.tamagochi.tamagochi.domain.sticker.StickerEvent;
import com.tamagochi.tamagochi.domain.sticker.StickerEventType;
import com.tamagochi.tamagochi.repository.sticker.StickerEventRepository;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@ConditionalOnProperty(name = "tamagotchi.sticker.enabled", havingValue = "true")
public class StickerEventRecorder {

    static final int QUEUE_MAX = 10_000;
    static final int PER_MINUTE = 60;

    private final StickerEventRepository repository;
    private final StickerService stickerService;
    private final Clock clock;
    private final ExecutorService executor;
    private final ConcurrentHashMap<Long, long[]> rate = new ConcurrentHashMap<>();

    @Autowired
    public StickerEventRecorder(StickerEventRepository repository, StickerService stickerService, Clock clock) {
        this.repository = repository;
        this.stickerService = stickerService;
        this.clock = clock;
        this.executor = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(QUEUE_MAX), r -> {
            Thread t = new Thread(r, "sticker-event");
            t.setDaemon(true);
            return t;
        });
    }

    @PreDestroy
    void stop() {
        executor.shutdown();
        try {
            executor.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public boolean record(Long userId, String typeRaw, String packRaw, String detailRaw, Integer count) {
        try {
            if (userId == null || typeRaw == null) return false;
            StickerEventType type;
            try {
                type = StickerEventType.valueOf(typeRaw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return false;
            }
            if (!type.fromApp()) return false;
            String detail = detailRaw == null || detailRaw.isBlank() ? null : detailRaw.trim().toUpperCase(Locale.ROOT);
            if (detail != null && !type.details().contains(detail)) return false;
            String pack = packRaw == null || packRaw.isBlank() ? null
                    : stickerService.catalog().pack(packRaw).map(p -> p.id()).orElse(null);
            Integer amount = count == null || count < 0 || count > 100 ? null : count;
            if (!allow(userId)) return false;
            Instant now = clock.instant();
            executor.execute(() -> {
                try {
                    repository.save(new StickerEvent(userId, type, pack, null, amount, detail, now));
                } catch (Exception e) {
                    log.warn("스티커 화면 사건 저장 실패 (버림) - user: {}, type: {}", userId, type, e);
                }
            });
            return true;
        } catch (Exception e) {
            log.warn("스티커 화면 사건을 넣지 못함 (버림) - user: {}, type: {}", userId, typeRaw, e);
            return false;
        }
    }

    private boolean allow(Long userId) {
        long minute = clock.millis() / 60_000;
        long[] slot = rate.compute(userId, (k, v) -> v == null || v[0] != minute ? new long[]{minute, 1} : new long[]{minute, v[1] + 1});
        if (rate.size() > 50_000) rate.entrySet().removeIf(e -> e.getValue()[0] != minute);
        return slot[1] <= PER_MINUTE;
    }
}
