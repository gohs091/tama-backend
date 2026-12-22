package com.tamagochi.tamagochi.service.tamagotchi;

import com.tamagochi.tamagochi.domain.land.LandCatalog;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionTrace;
import com.tamagochi.tamagochi.domain.tamagotchi.PetForm;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.repository.tamagotchi.PetFormRepository;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.DoubleSupplier;

@Slf4j
@Service
public class PetFormRecorder {
    static final int QUEUE_MAX = 10_000;

    private final PetFormRepository forms;
    private final Clock clock;
    private final Executor executor;
    private final DoubleSupplier random;

    @Autowired
    public PetFormRecorder(PetFormRepository forms, Clock clock) {
        this(forms, clock, boundedExecutor(), () -> ThreadLocalRandom.current().nextDouble());
    }

    PetFormRecorder(PetFormRepository forms, Clock clock, Executor executor, DoubleSupplier random) {
        this.forms = forms;
        this.clock = clock;
        this.executor = executor;
        this.random = random;
    }

    private static ExecutorService boundedExecutor() {
        return new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(QUEUE_MAX), r -> {
            Thread t = new Thread(r, "pet-form-record");
            t.setDaemon(true);
            return t;
        });
    }

    @PreDestroy
    void stop() {
        if (!(executor instanceof ExecutorService service)) return;
        service.shutdown();
        try {
            if (!service.awaitTermination(5, TimeUnit.SECONDS)) log.warn("모습 기록 저장이 5초 안에 끝나지 않음");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public void record(Long userId, Tamagotchi pet) {
        try {
            if (userId == null || pet == null) return;
            List<EvolutionTrace> traces = pet.takeEvolutionTraces();
            if (traces.isEmpty()) return;
            LocalDateTime at = LocalDateTime.now(clock);
            for (EvolutionTrace t : traces) {
                PetForm form = toForm(userId, t, at);
                afterCommit(() -> {
                    log.info("모습 기록 - user={}, pet={}, {} -> {} ({}), 잉크 칸 main={} family1={} family2={}, 쓰인 잉크={} ({}), Lv.{}, 위력 {}, 무게 {}",
                            userId, t.petPublicId(), t.from(), t.to(), t.how(), t.inkMain(), t.inkFamily1(), t.inkFamily2(),
                            form.getInkUsed(), form.getInkGrade(), t.level(), t.might(), t.weightDg());
                    submit(form);
                });
            }
        } catch (RuntimeException e) {
            log.warn("모습 기록을 넣지 못함 - user={}", userId, e);
        }
    }

    private PetForm toForm(Long userId, EvolutionTrace t, LocalDateTime at) {
        String used = t.inkUsed();
        String grade = LandCatalog.ink(used).map(i -> i.grade().name()).orElse(null);
        String region = LandCatalog.homeRegion(used).orElse(null);
        return new PetForm(userId, t, grade, region, random.getAsDouble(), random.getAsDouble(), at);
    }

    private void afterCommit(Runnable work) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            run(work);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                run(work);
            }
        });
    }

    private static void run(Runnable work) {
        try {
            work.run();
        } catch (RuntimeException e) {
            log.warn("모습 기록을 넣지 못함", e);
        }
    }

    private void submit(PetForm form) {
        String what = form.getPetPublicId() + " " + form.getStage();
        try {
            executor.execute(() -> {
                try {
                    save(form);
                } catch (Exception e) {
                    log.warn("모습 기록 저장 실패 - {}", what, e);
                }
            });
        } catch (RuntimeException e) {
            log.warn("모습 기록이 밀려 버림 - {}: {}", what, e.toString());
        }
    }

    private void save(PetForm form) {
        if (forms.existsByPetPublicIdAndStage(form.getPetPublicId(), form.getStage())) return;
        try {
            forms.saveAndFlush(form);
        } catch (DataIntegrityViolationException e) {
        }
    }
}
