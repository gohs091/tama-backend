package com.tamagochi.tamagochi.service.tamagotchi;

import com.tamagochi.tamagochi.domain.tamagotchi.PetGrowDay;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.repository.tamagotchi.PetGrowDayRepository;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
public class PetGrowRecorder {

    static final int FLUSH_SECONDS = 60;
    static final int MAX_ATTEMPTS = 3;
    static final int MAX_PENDING = 50_000;

    private final PetGrowDayRepository repository;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final ScheduledExecutorService flusher;

    private final ConcurrentHashMap<Key, Delta> pending = new ConcurrentHashMap<>();

    @Autowired
    public PetGrowRecorder(PetGrowDayRepository repository, PlatformTransactionManager txManager, Clock clock) {
        this(repository, txManager, clock, true);
    }

    PetGrowRecorder(PetGrowDayRepository repository, PlatformTransactionManager txManager, Clock clock, boolean schedule) {
        this.repository = repository;
        this.tx = new TransactionTemplate(txManager);
        this.clock = clock;
        if (schedule) {
            this.flusher = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "pet-grow-flush");
                t.setDaemon(true);
                return t;
            });
            this.flusher.scheduleWithFixedDelay(this::flushQuietly, FLUSH_SECONDS, FLUSH_SECONDS, TimeUnit.SECONDS);
        } else {
            this.flusher = null;
        }
    }

    @PreDestroy
    void stop() {
        if (flusher != null) {
            flusher.shutdown();
            try {
                flusher.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        flushQuietly();
    }

    public void hunted(Long userId, Tamagotchi pet) {
        add(userId, pet, d -> d.hunts++, Kind.HUNT);
    }

    public void trained(Long userId, Tamagotchi pet) {
        add(userId, pet, d -> d.trainings++, Kind.TRAIN);
    }

    public void cared(Long userId, Tamagotchi pet, int meats, int pills, LocalDateTime starveSinceBefore, LocalDateTime exhaustSinceBefore) {
        try {
            if (pet == null) return;
            LocalDateTime wall = LocalDateTime.now();
            long starve = starveSinceBefore != null && pet.getHungryStartedAt() == null ? minutes(starveSinceBefore, wall) : -1;
            long exhaust = exhaustSinceBefore != null && pet.getStrengthEmptySince() == null ? minutes(exhaustSinceBefore, wall) : -1;
            int m = Math.max(0, meats), p = Math.max(0, pills);
            if (m == 0 && p == 0 && starve < 0 && exhaust < 0) return;
            add(userId, pet, d -> {
                d.meats += m;
                d.pills += p;
                if (starve >= 0) { d.starveSpells++; d.starveMinutes += starve; }
                if (exhaust >= 0) { d.exhaustSpells++; d.exhaustMinutes += exhaust; }
            }, m > 0 && p > 0 ? Kind.MEAT_AND_PILL : m > 0 ? Kind.MEAT : p > 0 ? Kind.PILL : null);
        } catch (RuntimeException e) {
            log.warn("키운 방향 기록을 넣지 못함 - 먹이 user={}", userId, e);
        }
    }

    private static long minutes(LocalDateTime from, LocalDateTime to) {
        return Math.max(0, Duration.between(from, to).toMinutes());
    }

    private enum Kind { HUNT, TRAIN, MEAT, PILL, MEAT_AND_PILL }

    private void add(Long userId, Tamagotchi pet, java.util.function.Consumer<Delta> change, Kind kind) {
        try {
            if (userId == null || pet == null || pet.getPublicId() == null) return;
            String petId = pet.getPublicId();
            LocalDateTime at = LocalDateTime.now(clock);
            Key key = new Key(petId, at.toLocalDate());
            afterCommit(() -> {
                if (!pending.containsKey(key) && pending.size() >= MAX_PENDING) {
                    log.warn("키운 방향 기록이 밀려 버림 - pet={}", petId);
                    return;
                }
                pending.compute(key, (k, d) -> {
                    Delta delta = d == null ? new Delta(userId) : d;
                    change.accept(delta);
                    if (kind == Kind.HUNT) delta.lastHuntAt = at;
                    if (kind == Kind.TRAIN) delta.lastTrainAt = at;
                    if (kind == Kind.MEAT || kind == Kind.MEAT_AND_PILL) delta.lastMeatAt = at;
                    if (kind == Kind.PILL || kind == Kind.MEAT_AND_PILL) delta.lastPillAt = at;
                    return delta;
                });
            });
        } catch (RuntimeException e) {
            log.warn("키운 방향 기록을 넣지 못함 - user={}", userId, e);
        }
    }

    private static void afterCommit(Runnable work) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            runQuietly(work);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                runQuietly(work);
            }
        });
    }

    private static void runQuietly(Runnable work) {
        try {
            work.run();
        } catch (RuntimeException e) {
            log.warn("키운 방향 기록을 넣지 못함", e);
        }
    }

    private void flushQuietly() {
        try {
            flush();
        } catch (RuntimeException e) {
            log.warn("키운 방향 기록 쓰기 실패", e);
        }
    }

    synchronized int flush() {
        int written = 0;
        List<Key> keys = new ArrayList<>(pending.keySet());
        for (Key key : keys) {
            Delta d = pending.remove(key);
            if (d == null) continue;
            try {
                write(key, d);
                written++;
            } catch (RuntimeException e) {
                d.attempts++;
                if (d.attempts >= MAX_ATTEMPTS) {
                    log.warn("키운 방향 기록을 버림 ({}번 실패) - pet={}, date={}", d.attempts, key.petId(), key.date(), e);
                } else {
                    log.warn("키운 방향 기록 쓰기 실패, 다음에 다시 - pet={}, date={}: {}", key.petId(), key.date(), e.toString());
                    pending.merge(key, d, Delta::absorb);
                }
            }
        }
        return written;
    }

    private void write(Key key, Delta d) {
        LocalDateTime now = LocalDateTime.now(clock);
        try {
            tx.executeWithoutResult(s -> upsert(key, d, now));
        } catch (DataIntegrityViolationException e) {
            tx.executeWithoutResult(s -> upsert(key, d, now));
        }
    }

    private void upsert(Key key, Delta d, LocalDateTime now) {
        PetGrowDay row = repository.findByPetPublicIdAndGrowDate(key.petId(), key.date())
                .orElseGet(() -> new PetGrowDay(d.userId, key.petId(), key.date(), now));
        row.add(d.hunts, d.trainings, d.meats, d.pills, d.lastHuntAt, d.lastTrainAt, d.lastMeatAt, d.lastPillAt,
                d.starveSpells, d.starveMinutes, d.exhaustSpells, d.exhaustMinutes, now);
        if (row.getId() == null) repository.saveAndFlush(row);
    }

    record Key(String petId, LocalDate date) {
        Key {
            Objects.requireNonNull(petId);
            Objects.requireNonNull(date);
        }
    }

    static final class Delta {
        final Long userId;
        int hunts, trainings, meats, pills, starveSpells, exhaustSpells, attempts;
        long starveMinutes, exhaustMinutes;
        LocalDateTime lastHuntAt, lastTrainAt, lastMeatAt, lastPillAt;

        Delta(Long userId) {
            this.userId = userId;
        }

        Delta absorb(Delta other) {
            Delta sum = new Delta(this.userId);
            sum.hunts = hunts + other.hunts;
            sum.trainings = trainings + other.trainings;
            sum.meats = meats + other.meats;
            sum.pills = pills + other.pills;
            sum.starveSpells = starveSpells + other.starveSpells;
            sum.exhaustSpells = exhaustSpells + other.exhaustSpells;
            sum.starveMinutes = starveMinutes + other.starveMinutes;
            sum.exhaustMinutes = exhaustMinutes + other.exhaustMinutes;
            sum.lastHuntAt = later(lastHuntAt, other.lastHuntAt);
            sum.lastTrainAt = later(lastTrainAt, other.lastTrainAt);
            sum.lastMeatAt = later(lastMeatAt, other.lastMeatAt);
            sum.lastPillAt = later(lastPillAt, other.lastPillAt);
            sum.attempts = Math.max(attempts, other.attempts);
            return sum;
        }

        private static LocalDateTime later(LocalDateTime a, LocalDateTime b) {
            if (a == null) return b;
            if (b == null) return a;
            return b.isAfter(a) ? b : a;
        }
    }
}
