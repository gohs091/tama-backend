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

/**
 * 모습 기록 (pet_form): 부화 · 진화 때 끄적이가 갖고 있던 잉크 칸과 그 순간 스탯을 남긴다. 카드 듀얼 준비용이고 아직 읽는 곳은 없다.
 * 진화에 끼어들지 않는다 (UsageRecorder 와 같은 방식):
 * - 어느 메서드도 예외를 던지지 않는다. 저장에 실패하면 로그만 남기고 그 줄은 버린다.
 * - 부른 쪽이 트랜잭션 안이면 그 트랜잭션이 커밋된 뒤에, 스레드 하나짜리 실행기에서 저장한다 (되돌려진 진화는 남지 않는다).
 * - 같은 끄적이의 같은 모습이 이미 있으면 넘어간다 (유니크 제약이 마지막 방어).
 * 진화 로그 한 줄(잉크 칸 포함)은 커밋 뒤에 바로 남긴다: 저장을 잃었을 때 손으로 되살릴 수 있게.
 */
@Slf4j
@Service
public class PetFormRecorder {

    /** 쌓아 둘 수 있는 일의 수. 넘치면 그 줄은 버리고 로그만 남긴다 */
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
            // 쌓인 기록을 마저 쓰도록 잠깐 기다린다
            if (!service.awaitTermination(5, TimeUnit.SECONDS)) log.warn("모습 기록 저장이 5초 안에 끝나지 않음");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 이번 요청에서 이 끄적이가 부화 · 진화했으면 그 모습마다 한 줄을 남긴다. 진화하지 않았으면 아무것도 하지 않는다.
     * 진화가 일어날 수 있는 곳(부화 · 직접 진화 · 트레이닝 · 경험치 받기 · 광장 사냥 · 개발용)에서 사건 기록 바로 옆에서 부른다
     */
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

    /** 트랜잭션 안에서 불렸으면 커밋된 뒤에, 아니면 바로 */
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

    /** 실행기에 넣는다. 큐가 가득 찼거나 실행기가 닫혔으면 버리고 로그만 */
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
        if (forms.existsByPetPublicIdAndStage(form.getPetPublicId(), form.getStage())) return;   // 이미 있다
        try {
            forms.saveAndFlush(form);
        } catch (DataIntegrityViolationException e) {
            // 다른 곳에서 먼저 넣었다: 이미 있으니 됐다
        }
    }
}
