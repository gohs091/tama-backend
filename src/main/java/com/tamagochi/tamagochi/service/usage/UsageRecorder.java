package com.tamagochi.tamagochi.service.usage;

import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.usage.PetEvent;
import com.tamagochi.tamagochi.domain.usage.PetEventType;
import com.tamagochi.tamagochi.domain.usage.PlazaVisit;
import com.tamagochi.tamagochi.domain.usage.UserDailyVisit;
import com.tamagochi.tamagochi.repository.usage.PetEventRepository;
import com.tamagochi.tamagochi.repository.usage.PlazaVisitRepository;
import com.tamagochi.tamagochi.repository.usage.UserDailyVisitRepository;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
public class UsageRecorder {
    static final int QUEUE_MAX = 10_000;

    private final PetEventRepository petEvents;
    private final PlazaVisitRepository plazaVisits;
    private final UserDailyVisitRepository dailyVisits;
    private final Clock clock;
    private final Executor executor;

    private final Set<Long> seenToday = new HashSet<>();
    private LocalDate seenDate;

    @Autowired
    public UsageRecorder(PetEventRepository petEvents, PlazaVisitRepository plazaVisits, UserDailyVisitRepository dailyVisits, Clock clock) {
        this(petEvents, plazaVisits, dailyVisits, clock, boundedExecutor());
    }

    UsageRecorder(PetEventRepository petEvents, PlazaVisitRepository plazaVisits, UserDailyVisitRepository dailyVisits, Clock clock, Executor executor) {
        this.petEvents = petEvents;
        this.plazaVisits = plazaVisits;
        this.dailyVisits = dailyVisits;
        this.clock = clock;
        this.executor = executor;
    }

    private static ExecutorService boundedExecutor() {
        return new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(QUEUE_MAX), r -> {
            Thread t = new Thread(r, "usage-record");
            t.setDaemon(true);
            return t;
        });
    }

    @PreDestroy
    void stop() {
        if (!(executor instanceof ExecutorService service)) return;
        service.shutdown();
        try {
            if (!service.awaitTermination(5, TimeUnit.SECONDS)) log.warn("사용 기록 저장이 5초 안에 끝나지 않음");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public void petEvent(Long userId, String petPublicId, PetEventType type, EvolutionStage stage, String cause) {
        if (userId == null || type == null) return;
        try {
            LocalDateTime at = LocalDateTime.now(clock);
            String stageName = stage == null ? null : stage.name();
            afterCommit("끄적이 사건 " + type + " user=" + userId,
                    () -> petEvents.save(new PetEvent(userId, petPublicId, type, stageName, cause, at)));
        } catch (RuntimeException e) {
            log.warn("사용 기록을 넣지 못함 - 끄적이 사건 {} user={}", type, userId, e);
        }
    }

    public void stageChanged(Long userId, Tamagotchi pet, EvolutionStage before) {
        if (pet == null || pet.getEvolutionStage() == before) return;
        petEvent(userId, pet.getPublicId(), before == EvolutionStage.EGG ? PetEventType.HATCH : PetEventType.EVOLVE, pet.getEvolutionStage(), null);
    }

    public void plazaVisit(long userId, String kind, long enteredAtMs, long leftAtMs, int kills, int chats) {
        try {
            LocalDateTime entered = LocalDateTime.ofInstant(Instant.ofEpochMilli(enteredAtMs), clock.getZone());
            LocalDateTime left = LocalDateTime.ofInstant(Instant.ofEpochMilli(leftAtMs), clock.getZone());
            submit("광장 방문 user=" + userId, () -> plazaVisits.save(new PlazaVisit(userId, kind, entered, left, kills, chats)));
        } catch (RuntimeException e) {
            log.warn("사용 기록을 넣지 못함 - 광장 방문 user={}", userId, e);
        }
    }

    public void visited(Long userId) {
        if (userId == null) return;
        try {
            LocalDate today = LocalDate.now(clock);
            if (!markSeen(userId, today)) return;
            LocalDateTime at = LocalDateTime.now(clock);
            boolean queued = submit("접속 user=" + userId, () -> {
                try {
                    saveDailyVisit(userId, today, at);
                } catch (RuntimeException e) {
                    forget(userId, today);
                    throw e;
                }
            });
            if (!queued) forget(userId, today);
        } catch (RuntimeException e) {
            log.warn("사용 기록을 넣지 못함 - 접속 user={}", userId, e);
        }
    }

    private void saveDailyVisit(Long userId, LocalDate day, LocalDateTime at) {
        if (dailyVisits.existsByUserIdAndVisitDate(userId, day)) return;
        try {
            dailyVisits.saveAndFlush(new UserDailyVisit(userId, day, at));
        } catch (DataIntegrityViolationException e) {
        }
    }

    private synchronized boolean markSeen(Long userId, LocalDate today) {
        if (!today.equals(seenDate)) {
            seenDate = today;
            seenToday.clear();
        }
        return seenToday.add(userId);
    }

    private synchronized void forget(Long userId, LocalDate day) {
        if (day.equals(seenDate)) seenToday.remove(userId);
    }

    private void afterCommit(String what, Runnable write) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            submit(what, write);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                submit(what, write);
            }
        });
    }

    private boolean submit(String what, Runnable write) {
        try {
            executor.execute(() -> {
                try {
                    write.run();
                } catch (Exception e) {
                    log.warn("사용 기록 저장 실패 - {}", what, e);
                }
            });
            return true;
        } catch (RuntimeException e) {
            log.warn("사용 기록이 밀려 버림 - {}: {}", what, e.toString());
            return false;
        }
    }
}
