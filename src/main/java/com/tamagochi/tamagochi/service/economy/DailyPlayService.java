package com.tamagochi.tamagochi.service.economy;

import com.tamagochi.tamagochi.domain.economy.DailyPlay;
import com.tamagochi.tamagochi.repository.economy.DailyPlayRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 하루 칸(daily_play): 유저 · 한국 날짜마다 사냥 · 스파링 · 먹이기 수. 오늘은 서버 시계(Clock 빈, Asia/Seoul)의 날짜다.
 *
 * 부르는 자리의 규칙: 끄적이 · 지갑 엔티티를 고치기 전에 부른다 (네이티브 쿼리는 쌓인 변경을 먼저 flush 한다.
 * 늘 하루 칸 → 끄적이 → 지갑 순으로 잠그게 한다). addHunt · addSpar 는 예외를 삼키지 않는다 — 수가 틀리면 상한이 틀리니,
 * 실패하면 그 한 마리 · 한 판이 통째로 되돌려진다.
 */
@Slf4j
@Service
public class DailyPlayService {

    private final DailyPlayRepository repository;
    private final Clock clock;
    private final TransactionTemplate separate;

    public DailyPlayService(DailyPlayRepository repository, Clock clock, PlatformTransactionManager txManager) {
        this.repository = repository;
        this.clock = clock;
        this.separate = new TransactionTemplate(txManager);
        this.separate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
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
        LocalDateTime now = LocalDateTime.now(clock);
        if (repository.addHunts(userId, day, 1, now) == 0) {
            repository.open(userId, day, now);
            repository.addHunts(userId, day, 1, now);
        }
        return repository.hunts(userId, day);
    }

    /** 오늘 스파링 수를 하나 올리고, 올린 뒤의 수(오늘 몇 판째인가, 1부터)를 돌려준다. 부른 쪽 트랜잭션에 들어간다 */
    @Transactional
    public int addSpar(long userId) {
        LocalDate day = today();
        LocalDateTime now = LocalDateTime.now(clock);
        if (repository.addSpars(userId, day, 1, now) == 0) {
            repository.open(userId, day, now);
            repository.addSpars(userId, day, 1, now);
        }
        return repository.spars(userId, day);
    }

    /**
     * 오늘 먹인 수를 n 올린다 (잉크 퀘스트의 세기일 뿐이다). 먹이기를 막지 않게: 부른 트랜잭션이 커밋된 뒤에 따로 쓰고,
     * 실패하면 로그만 남긴다. 먹이기가 실패해 되돌려지면 세지 않는다. 트랜잭션 밖에서 부르면 바로 쓴다.
     * 날짜는 부른 순간의 한국 날짜다.
     */
    public void addCares(long userId, int n) {
        if (n <= 0) return;
        LocalDate day = today();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    writeCares(userId, day, n);
                }
            });
        } else {
            writeCares(userId, day, n);
        }
    }

    private void writeCares(long userId, LocalDate day, int n) {
        try {
            separate.executeWithoutResult(status -> {
                LocalDateTime now = LocalDateTime.now(clock);
                if (repository.addCares(userId, day, n, now) == 0) {
                    repository.open(userId, day, now);
                    repository.addCares(userId, day, n, now);
                }
            });
        } catch (RuntimeException e) {
            log.warn("하루 칸 먹이기 세기 실패 - user: {}, n: {}", userId, n, e);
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
