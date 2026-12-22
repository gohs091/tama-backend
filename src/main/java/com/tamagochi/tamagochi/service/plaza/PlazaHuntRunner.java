package com.tamagochi.tamagochi.service.plaza;

import com.tamagochi.tamagochi.service.plaza.PlazaService.HuntResult;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

@Slf4j
@Component
public class PlazaHuntRunner implements PlazaService.Hunts {

    private final HuntService huntService;
    private final PlazaService plazaService;
    static final int QUEUE_MAX = 10_000;
    private final ExecutorService executor;

    @org.springframework.beans.factory.annotation.Autowired
    public PlazaHuntRunner(HuntService huntService, PlazaService plazaService) {
        this(huntService, plazaService, boundedExecutor("plaza-hunt", QUEUE_MAX));
    }

    PlazaHuntRunner(HuntService huntService, PlazaService plazaService, ExecutorService executor) {
        this.huntService = huntService;
        this.plazaService = plazaService;
        this.executor = executor;
    }

    static ExecutorService boundedExecutor(String name, int queueMax) {
        return new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(queueMax), r -> {
            Thread t = new Thread(r, name);
            t.setDaemon(true);
            return t;
        });
    }

    @PostConstruct
    void install() {
        plazaService.setHunts(this);
    }

    @PreDestroy
    void stop() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) log.warn("광장 사냥 지급이 5초 안에 끝나지 않음");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void kill(long userId, String enemyKey, boolean questTick, Consumer<HuntResult> done) {
        executor.execute(() -> {
            try {
                HuntResult r = huntService.hunt(userId, enemyKey, questTick);
                if (r != null) done.accept(r);
            } catch (Exception e) {
                log.warn("광장 사냥 지급 실패 - user: {}, enemy: {}", userId, enemyKey, e);
            }
        });
    }
}
