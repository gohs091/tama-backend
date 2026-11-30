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

/**
 * 키운 방향 기록 (pet_grow_day): 광장 사냥 · 트레이닝 · 고기 · 알약과, 먹여서 끝난 굶주림 · 기운 없음 구간을 끄적이 · 날짜마다 센다.
 * 카드 듀얼 준비용이고 아직 읽는 곳은 없다. 원래 동작에 끼어들지 않는다 (UsageRecorder · PetFormRecorder 와 같은 뜻):
 * - 어느 공개 메서드도 예외를 던지지 않는다.
 * - 부른 쪽이 트랜잭션 안이면 커밋된 뒤에만 센다 (되돌려진 사냥 · 트레이닝 · 먹이는 세지 않는다).
 * - 부른 자리에서는 메모리의 칸에 숫자만 더하고 바로 돌아간다. DB 쓰기는 따로 도는 스레드 하나가 {@link #FLUSH_SECONDS}초마다
 *   끄적이 · 날짜 한 줄에 한 번씩 몰아서 한다: 광장에서 1분에 여러 마리를 잡아도 쓰기는 한 번이다.
 *   (스프링의 @Scheduled 스레드는 TamagotchiScheduler 의 1분 틱과 같이 쓰므로 쓰지 않는다)
 * - 저장에 실패한 몫은 다음 번에 다시 해 보고, {@link #MAX_ATTEMPTS}번 실패하면 로그만 남기고 버린다.
 *   서버가 갑자기 꺼지면 마지막 몫(최대 {@link #FLUSH_SECONDS}초)은 잃는다. 정상 종료면 마저 쓴다.
 */
@Slf4j
@Service
public class PetGrowRecorder {

    static final int FLUSH_SECONDS = 60;
    static final int MAX_ATTEMPTS = 3;
    /** 모아 둘 수 있는 끄적이 · 날짜 칸 수. 넘치면 새 칸은 버리고 로그만 남긴다 */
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

    /** schedule=false 면 저절로 쓰지 않는다 (테스트가 {@link #flush()}를 직접 부른다) */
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
        flushQuietly();   // 모아 둔 몫을 마저 쓴다
    }

    // ── 부르는 곳

    /** 광장에서 한 마리를 잡았다 */
    public void hunted(Long userId, Tamagotchi pet) {
        add(userId, pet, d -> d.hunts++, Kind.HUNT);
    }

    /** 트레이닝 한 판을 마쳤다 */
    public void trained(Long userId, Tamagotchi pet) {
        add(userId, pet, d -> d.trainings++, Kind.TRAIN);
    }

    /**
     * 먹였다 (고기 meats 개 · 알약 pills 개. 탑 도시락은 둘 다 0). 먹이기 전의 굶주림 · 기운 없음 시작 시각을 받아,
     * 이번에 끝났으면(먹인 뒤 끄적이에게서 사라졌으면) 그 구간의 길이를 더한다.
     */
    public void cared(Long userId, Tamagotchi pet, int meats, int pills, LocalDateTime starveSinceBefore, LocalDateTime exhaustSinceBefore) {
        try {
            if (pet == null) return;
            // 굶주림 · 기운 없음 시작 시각은 끄적이 쪽이 LocalDateTime.now() 로 적으므로 같은 시계로 잰다 (운영은 둘 다 한국 시간)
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

    // ── 모으기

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

    /** 트랜잭션 안에서 불렸으면 커밋된 뒤에, 아니면 바로 */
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

    // ── 쓰기

    private void flushQuietly() {
        try {
            flush();
        } catch (RuntimeException e) {
            log.warn("키운 방향 기록 쓰기 실패", e);
        }
    }

    /** 모아 둔 몫을 끄적이 · 날짜 한 줄에 한 번씩 쓴다. 쓴 줄 수를 돌려준다 */
    synchronized int flush() {
        int written = 0;
        List<Key> keys = new ArrayList<>(pending.keySet());
        for (Key key : keys) {
            Delta d = pending.remove(key);   // 떼어 낸 뒤에 들어오는 몫은 새 칸에 모인다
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
            tx.executeWithoutResult(s -> upsert(key, d, now));   // 같은 줄이 방금 생겼다: 이번에는 더한다
        }
    }

    private void upsert(Key key, Delta d, LocalDateTime now) {
        PetGrowDay row = repository.findByPetPublicIdAndGrowDate(key.petId(), key.date())
                .orElseGet(() -> new PetGrowDay(d.userId, key.petId(), key.date(), now));
        row.add(d.hunts, d.trainings, d.meats, d.pills, d.lastHuntAt, d.lastTrainAt, d.lastMeatAt, d.lastPillAt,
                d.starveSpells, d.starveMinutes, d.exhaustSpells, d.exhaustMinutes, now);
        if (row.getId() == null) repository.saveAndFlush(row);
    }

    /** 끄적이 · 날짜 한 칸 */
    record Key(String petId, LocalDate date) {
        Key {
            Objects.requireNonNull(petId);
            Objects.requireNonNull(date);
        }
    }

    /** 한 칸에 모인 몫. pending.compute 안에서만 바꾼다 */
    static final class Delta {
        final Long userId;
        int hunts, trainings, meats, pills, starveSpells, exhaustSpells, attempts;
        long starveMinutes, exhaustMinutes;
        LocalDateTime lastHuntAt, lastTrainAt, lastMeatAt, lastPillAt;

        Delta(Long userId) {
            this.userId = userId;
        }

        /** 다시 해 볼 몫(this)에 그사이 새로 모인 몫(other)을 더한다 */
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
