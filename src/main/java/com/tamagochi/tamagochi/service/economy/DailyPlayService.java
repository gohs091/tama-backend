package com.tamagochi.tamagochi.service.economy;

import com.tamagochi.tamagochi.domain.economy.DailyPlay;
import com.tamagochi.tamagochi.repository.economy.DailyPlayRepository;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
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

/**
 * 하루 칸(daily_play): 유저 · 한국 날짜마다 사냥 · 스파링 · 먹이기 수. 오늘은 서버 시계(Clock 빈, Asia/Seoul)의 날짜다.
 * 올리기는 한 문장의 upsert 다 (DailyPlayRepository.bump*: 첫 올리기가 겹쳐도 MySQL 갭 잠금 교착이 없다).
 *
 * 두 가지 길이 있다.
 * <ul>
 *   <li>addHunt · addSpar: 지급과 같은 트랜잭션에서 올리고 "오늘 몇 번째"를 돌려준다. 가벼운 사냥 · 스파링이 켜져 있을 때 하루 상한이
 *       이 수를 읽는다. 예외를 삼키지 않는다 — 수가 틀리면 상한이 틀리니, 실패하면 그 한 마리 · 한 판이 통째로 되돌려진다.
 *       부르는 자리의 규칙: 끄적이 · 지갑 엔티티를 고치기 전에 부른다 (네이티브 쿼리는 쌓인 변경을 먼저 flush 한다.
 *       늘 하루 칸 → 끄적이 → 지갑 순으로 잠그게 한다).</li>
 *   <li>addHuntLater · addSparLater · addCares: 수집 기록과 퀘스트의 세기일 뿐일 때. 부른 트랜잭션이 커밋된 뒤 이 서비스만의
 *       스레드 하나(daily-play-write)가 쓴다. 되돌려진 일은 세지 않고, 쓰기가 실패하거나 밀리면 로그만 남긴다 — 사냥 · 스파링 ·
 *       먹이기를 막지 않고, 요청 스레드가 커넥션을 하나 더 잡지도 않는다. 날짜는 부른 순간의 한국 날짜다.</li>
 * </ul>
 */
@Slf4j
@Service
public class DailyPlayService {

    static final int QUEUE_MAX = 10_000;

    private enum Kind { HUNT, SPAR, CARE }

    private final DailyPlayRepository repository;
    private final Clock clock;
    private final ExecutorService writer = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
            new LinkedBlockingQueue<>(QUEUE_MAX), r -> {
                Thread t = new Thread(r, "daily-play-write");
                t.setDaemon(true);
                return t;
            });

    public DailyPlayService(DailyPlayRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public record Counts(int hunts, int spars, int cares) {
        public static final Counts ZERO = new Counts(0, 0, 0);
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    /** 오늘 사냥 수를 하나 올리고, 올린 뒤의 수(오늘 몇 마리째인가, 1부터)를 돌려준다. 부른 쪽 트랜잭션에 들어간다 */
    @Transactional
    public int addHunt(long userId) {
        LocalDate day = today();
        repository.bumpHunts(userId, day, 1, LocalDateTime.now(clock));
        return repository.hunts(userId, day);
    }

    /** 오늘 스파링 수를 하나 올리고, 올린 뒤의 수(오늘 몇 판째인가, 1부터)를 돌려준다. 부른 쪽 트랜잭션에 들어간다 */
    @Transactional
    public int addSpar(long userId) {
        LocalDate day = today();
        repository.bumpSpars(userId, day, 1, LocalDateTime.now(clock));
        return repository.spars(userId, day);
    }

    /** 오늘 사냥 수를 커밋 뒤에 하나 올린다 (가벼운 사냥이 꺼져 있을 때: 실패해도 사냥을 막지 않는다) */
    public void addHuntLater(long userId) {
        later(userId, Kind.HUNT, 1);
    }

    /** 오늘 스파링 수를 커밋 뒤에 하나 올린다 (가벼운 스파링이 꺼져 있을 때: 실패해도 스파링을 막지 않는다) */
    public void addSparLater(long userId) {
        later(userId, Kind.SPAR, 1);
    }

    /** 오늘 먹인 수를 커밋 뒤에 n 올린다 (잉크 퀘스트의 세기일 뿐이다. 실패해도 먹이기를 막지 않는다) */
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
        } catch (RuntimeException e) {   // 큐가 가득 찼거나 닫혔다
            log.warn("하루 칸 세기가 밀려 버림 - user: {}, {} +{}: {}", userId, kind, n, e.toString());
        }
    }

    /** 테스트용: 지금까지 넣은 커밋 뒤 쓰기가 끝날 때까지 기다린다 */
    void awaitWrites() {
        try {
            writer.submit(() -> { }).get(30, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException("하루 칸 쓰기를 기다리지 못했다", e);
        }
    }

    /** 정상 종료면 밀린 쓰기를 마저 한다 (잠깐만 기다린다) */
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

    /** 오늘의 수. 줄이 없으면 0 · 0 · 0 (줄을 만들지 않는다) */
    @Transactional(readOnly = true)
    public Counts today(long userId) {
        return repository.findByUserIdAndPlayDate(userId, today())
                .map(d -> new Counts(d.getHunts(), d.getSpars(), d.getCares()))
                .orElse(Counts.ZERO);
    }

    /** from ~ to (둘 다 포함) 의 합 */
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
