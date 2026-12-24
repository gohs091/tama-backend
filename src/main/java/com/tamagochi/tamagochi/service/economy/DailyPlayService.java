package com.tamagochi.tamagochi.service.economy;

import com.tamagochi.tamagochi.domain.economy.DailyPlay;
import com.tamagochi.tamagochi.repository.economy.DailyPlayRepository;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

@Slf4j
@Service
public class DailyPlayService {

    static final int QUEUE_MAX = 10_000;
    static final long PROBE_USER_ID = 0L;
    static final int TRIP_AFTER = 5;

    private enum Inline { UNCHECKED, READY, OFF }

    private enum Kind { HUNT, SPAR, CARE }

    private final DailyPlayRepository repository;
    private final Clock clock;
    private final TransactionTemplate probeTx;
    private volatile Inline inline = Inline.UNCHECKED;
    private final AtomicInteger inlineFailures = new AtomicInteger();
    private final ExecutorService writer = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
            new LinkedBlockingQueue<>(QUEUE_MAX), r -> {
                Thread t = new Thread(r, "daily-play-write");
                t.setDaemon(true);
                return t;
            });

    public DailyPlayService(DailyPlayRepository repository, Clock clock, PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.clock = clock;
        this.probeTx = new TransactionTemplate(transactionManager);
        this.probeTx.setTimeout(10);
    }

    public boolean inlineReady() {
        return inline == Inline.READY;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void checkOnStartup() {
        checkInline();
    }

    boolean checkInline() {
        LocalDate day = today();
        try {
            Boolean ok = probeTx.execute(status -> {
                status.setRollbackOnly();
                LocalDateTime now = LocalDateTime.now(clock);
                repository.bumpHunts(PROBE_USER_ID, day, 0, now);
                repository.bumpSpars(PROBE_USER_ID, day, 0, now);
                return repository.hunts(PROBE_USER_ID, day) != null && repository.spars(PROBE_USER_ID, day) != null;
            });
            if (Boolean.TRUE.equals(ok)) {
                inlineFailures.set(0);
                inline = Inline.READY;
                log.info("하루 칸 점검 통과 - 가벼운 사냥 · 스파링은 지급과 같은 트랜잭션에서 센다 (date: {})", day);
                return true;
            }
            inline = Inline.OFF;
            log.error("하루 칸 점검 실패 - 올린 줄을 읽지 못했다. 이 서버가 떠 있는 동안 가벼운 사냥 · 스파링을 끄고 예전 규칙으로 돈다 (date: {})", day);
        } catch (RuntimeException e) {
            inline = Inline.OFF;
            log.error("하루 칸 점검 실패 - 이 서버가 떠 있는 동안 가벼운 사냥 · 스파링을 끄고 예전 규칙으로 돈다 (date: {}): {}", day, e.toString(), e);
        }
        return false;
    }

    private void inlineFailed(RuntimeException e) {
        int failures = inlineFailures.incrementAndGet();
        if (failures >= TRIP_AFTER && inline == Inline.READY) {
            inline = Inline.OFF;
            log.error("하루 칸 세기가 {}번 잇달아 실패 - 이 서버가 떠 있는 동안 가벼운 사냥 · 스파링을 끄고 예전 규칙으로 돈다: {}", failures, e.toString());
        }
    }

    public record Counts(int hunts, int spars, int cares) {
        public static final Counts ZERO = new Counts(0, 0, 0);
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    @Transactional
    public int addHunt(long userId) {
        LocalDate day = today();
        try {
            repository.bumpHunts(userId, day, 1, LocalDateTime.now(clock));
            int n = repository.hunts(userId, day);
            inlineFailures.set(0);
            return n;
        } catch (RuntimeException e) {
            inlineFailed(e);
            throw e;
        }
    }

    @Transactional
    public int addSpar(long userId) {
        LocalDate day = today();
        try {
            repository.bumpSpars(userId, day, 1, LocalDateTime.now(clock));
            int n = repository.spars(userId, day);
            inlineFailures.set(0);
            return n;
        } catch (RuntimeException e) {
            inlineFailed(e);
            throw e;
        }
    }

    public void addHuntLater(long userId) {
        later(userId, Kind.HUNT, 1);
    }

    public void addSparLater(long userId) {
        later(userId, Kind.SPAR, 1);
    }

    public void addCares(long userId, int n) {
        later(userId, Kind.CARE, n);
    }

    private void later(long userId, Kind kind, int n) {
        if (n <= 0) return;
        LocalDate day = today();
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            submit(userId, kind, n, day);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                submit(userId, kind, n, day);
            }
        });
    }

    private void submit(long userId, Kind kind, int n, LocalDate day) {
        try {
            writer.execute(() -> {
                try {
                    LocalDateTime now = LocalDateTime.now(clock);
                    switch (kind) {
                        case HUNT -> repository.bumpHunts(userId, day, n, now);
                        case SPAR -> repository.bumpSpars(userId, day, n, now);
                        case CARE -> repository.bumpCares(userId, day, n, now);
                    }
                } catch (RuntimeException e) {
                    log.warn("하루 칸 세기 실패 - user: {}, {} +{}, date: {}", userId, kind, n, day, e);
                }
            });
        } catch (RuntimeException e) {
            log.warn("하루 칸 세기가 밀려 버림 - user: {}, {} +{}: {}", userId, kind, n, e.toString());
        }
    }

    void awaitWrites() {
        try {
            writer.submit(() -> { }).get(30, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException("하루 칸 쓰기를 기다리지 못했다", e);
        }
    }

    @PreDestroy
    void shutdown() {
        writer.shutdown();
        try {
            if (!writer.awaitTermination(5, TimeUnit.SECONDS)) writer.shutdownNow();
        } catch (InterruptedException e) {
            writer.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    @Transactional(readOnly = true)
    public Counts today(long userId) {
        return repository.findByUserIdAndPlayDate(userId, today())
                .map(d -> new Counts(d.getHunts(), d.getSpars(), d.getCares()))
                .orElse(Counts.ZERO);
    }

    @Transactional(readOnly = true)
    public Counts between(long userId, LocalDate from, LocalDate to) {
        List<DailyPlay> days = repository.findByUserIdAndPlayDateBetween(userId, from, to);
        int hunts = 0, spars = 0, cares = 0;
        for (DailyPlay d : days) {
            hunts += d.getHunts();
            spars += d.getSpars();
            cares += d.getCares();
        }
        return new Counts(hunts, spars, cares);
    }
}
