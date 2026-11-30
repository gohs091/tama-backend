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

/**
 * 기기에서 판정한 듀얼 결과를 duel_result 에 남긴다 (POST /api/duel/result). 수집 기록일 뿐이라 보상은 없다.
 * UsageRecorder · StickerEventRecorder 와 같은 방식이라 요청을 막지 않는다:
 * - 어느 메서드도 예외를 던지지 않는다. 저장에 실패하면 로그만 남긴다.
 * - 저장은 스레드 하나짜리 실행기에서 한다 (부른 쪽은 넣고 바로 돌아간다. 큐가 넘치면 버린다).
 * - 한 사람이 하루(한국 날짜)에 {@link #DAILY_CAP} 판을 넘게 보내면 넘친 것은 버린다 (실행기가 하나라 세기와 쓰기가 겹치지 않는다).
 * - 앱이 보낸 글자는 꼴을 보고, 맞지 않거나 너무 길면 비운다 (화면 글자 · 개인 정보가 들어오지 않게).
 * tamagotchi.duel.enabled 가 true 일 때만 만들어진다.
 */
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

    /** 결과 한 판을 넣는다. 넣었으면 true (버렸으면 false). 예외를 던지지 않는다 */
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
        } catch (Exception e) {   // 큐가 넘침 등
            log.warn("듀얼 결과를 넣지 못함 (버림) - user: {}", userId, e);
            return false;
        }
    }

    /** 영문 · 숫자 · 몇 가지 기호로 된 max 자까지의 글자만 (아니면 null) */
    static String word(String s, int max) {
        if (s == null) return null;
        String t = s.trim();
        if (t.isEmpty() || t.length() > max || !WORD.matcher(t).matches()) return null;
        return t;
    }

    private static Integer range(Integer v, int min, int max) {
        return v == null || v < min || v > max ? null : v;
    }

    /** 주머니 다섯을 쉼표로 (빈 칸 · 꼴이 맞지 않는 칸은 빈 글자). 없으면 null */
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
