package com.tamagochi.tamagochi.service.duel;

import com.tamagochi.tamagochi.controller.dto.DuelRequest;
import com.tamagochi.tamagochi.domain.duel.DuelBag;
import com.tamagochi.tamagochi.domain.duel.DuelResult;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.repository.duel.DuelResultRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

@Slf4j
@Service
@ConditionalOnProperty(name = "tamagotchi.duel.enabled", havingValue = "true")
public class DuelResultRecorder {

    static final int QUEUE_MAX = 10_000;
    static final int DAILY_CAP = 300;
    private static final Pattern WORD = Pattern.compile("[A-Za-z0-9_.:-]+");
    private static final List<String> MODES = List.of("DUEL", "LEAGUE");

    private final DuelResultRepository repository;
    private final TamagotchiRepository tamagotchiRepository;
    private final Clock clock;
    private final Executor executor;

    @Autowired
    public DuelResultRecorder(DuelResultRepository repository, TamagotchiRepository tamagotchiRepository, Clock clock) {
        this(repository, tamagotchiRepository, clock, boundedExecutor());
    }

    DuelResultRecorder(DuelResultRepository repository, TamagotchiRepository tamagotchiRepository, Clock clock, Executor executor) {
        this.repository = repository;
        this.tamagotchiRepository = tamagotchiRepository;
        this.clock = clock;
        this.executor = executor;
    }

    private static ExecutorService boundedExecutor() {
        return new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(QUEUE_MAX), r -> {
            Thread t = new Thread(r, "duel-result");
            t.setDaemon(true);
            return t;
        });
    }

    @PreDestroy
    void stop() {
        if (!(executor instanceof ExecutorService service)) return;
        service.shutdown();
        try {
            service.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public boolean record(Long userId, DuelRequest r) {
        try {
            if (userId == null || r == null) return false;
            LocalDateTime now = LocalDateTime.now(clock);
            String mode = word(r.getMode(), 10);
            mode = mode != null && MODES.contains(mode.toUpperCase(Locale.ROOT)) ? mode.toUpperCase(Locale.ROOT) : "DUEL";
            Integer round = range(r.getRound(), 1, 20);
            String pockets = pockets(r.getPockets());
            String plan = word(r.getPlan(), 20);
            DuelRequest.Foe foe = r.getFoe();
            String foeKind = foe == null ? null : word(foe.getKind(), 20);
            String foeKey = foe == null ? null : word(foe.getKey(), 60);
            Integer foeGrown = foe == null ? null : range(foe.getGrown(), 0, 2);
            Integer turns = range(r.getTurns(), 0, 10_000);
            Integer lifeMe = range(r.getLifeMe(), -100_000, 100_000);
            Integer lifeFoe = range(r.getLifeFoe(), -100_000, 100_000);
            String rule = word(r.getRule(), 20);
            Boolean won = r.getWon();
            String mode0 = mode;
            executor.execute(() -> {
                try {
                    if (repository.countByUserIdAndCreatedAtGreaterThanEqual(userId, now.toLocalDate().atStartOfDay()) >= DAILY_CAP) return;
                    Tamagotchi pet = tamagotchiRepository.findActiveByUserId(userId).orElse(null);
                    String petId = pet == null ? null : pet.getPublicId();
                    String stage = pet == null || pet.getEvolutionStage() == null ? null : pet.getEvolutionStage().name();
                    repository.save(new DuelResult(userId, petId, stage, mode0, round, pockets, plan, foeKind, foeKey, foeGrown,
                            won, turns, lifeMe, lifeFoe, rule, now));
                } catch (Exception e) {
                    log.warn("듀얼 결과 저장 실패 (버림) - user: {}", userId, e);
                }
            });
            return true;
        } catch (Exception e) {
            log.warn("듀얼 결과를 넣지 못함 (버림) - user: {}", userId, e);
            return false;
        }
    }

    static String word(String s, int max) {
        if (s == null) return null;
        String t = s.trim();
        if (t.isEmpty() || t.length() > max || !WORD.matcher(t).matches()) return null;
        return t;
    }

    private static Integer range(Integer v, int min, int max) {
        return v == null || v < min || v > max ? null : v;
    }

    static String pockets(List<String> pockets) {
        if (pockets == null || pockets.isEmpty()) return null;
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k < DuelBag.SIZE; k++) {
            if (k > 0) sb.append(',');
            String id = k < pockets.size() ? word(pockets.get(k), 40) : null;
            if (id != null) sb.append(id);
        }
        return sb.toString();
    }
}
