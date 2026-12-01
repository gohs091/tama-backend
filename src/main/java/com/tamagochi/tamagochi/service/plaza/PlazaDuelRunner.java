package com.tamagochi.tamagochi.service.plaza;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.tamagochi.tamagochi.domain.duel.DuelMatch;
import com.tamagochi.tamagochi.service.duel.DuelMatchService;
import com.tamagochi.tamagochi.service.duel.DuelMatchBook;
import com.tamagochi.tamagochi.service.duel.DuelViews.MatchView;
import com.tamagochi.tamagochi.service.plaza.PlazaService.DuelCheck;
import com.tamagochi.tamagochi.service.plaza.PlazaService.DuelPlayed;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * 광장 1대1 카드 듀얼(친선)의 DB 일: 두 사람이 나갈 수 있는지 보고, 수락하면 두 사람의 지금 끄적이 + 가방을 떠서 한 판을 계산해 duel_match 에 남긴다.
 * 광장 서비스는 잠금 하나로 도는 메모리 서비스라 DB 를 부르지 않으므로, 스레드 하나짜리 실행기에서 하고 끝나면 done 을 부른다.
 * 친선이라 잉크 · 하트 · 딱지는 아무것도 바뀌지 않는다.
 * 듀얼(tamagotchi.duel.enabled)과 1대1(tamagotchi.duel.friendly-enabled)이 둘 다 켜져 있을 때만 만들어져 광장에 붙는다 (아니면 광장은 듀얼 메시지를 무시한다).
 */
@Slf4j
@Component
@ConditionalOnProperty(name = {"tamagotchi.duel.enabled", "tamagotchi.duel.friendly-enabled"}, havingValue = "true")
public class PlazaDuelRunner implements PlazaService.Duels {

    static final int QUEUE_MAX = 1_000;
    private static final ObjectMapper JSON = new ObjectMapper().registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private final DuelMatchBook book;
    private final PlazaService plazaService;
    private final ExecutorService executor;

    @Autowired
    public PlazaDuelRunner(DuelMatchBook book, PlazaService plazaService) {
        this(book, plazaService, PlazaHuntRunner.boundedExecutor("plaza-duel", QUEUE_MAX));
    }

    PlazaDuelRunner(DuelMatchBook book, PlazaService plazaService, ExecutorService executor) {
        this.book = book;
        this.plazaService = plazaService;
        this.executor = executor;
    }

    @PostConstruct
    void install() {
        plazaService.setDuels(this);
    }

    @PreDestroy
    void stop() {
        plazaService.setDuels(null);
        executor.shutdown();
        try {
            executor.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** 광장 잠금 안에서 불린다: 일을 넣고 바로 돌아온다 (큐가 넘치면 예외 → 광장이 ERROR 로 답한다) */
    @Override
    public void check(long askerUserId, long targetUserId, Consumer<DuelCheck> done) {
        executor.execute(() -> {
            DuelCheck c;
            try {
                DuelMatchBook.Ready a = book.ready(askerUserId);
                DuelMatchBook.Ready b = a.ok() ? book.ready(targetUserId) : null;
                c = !a.ok() ? new DuelCheck("asker", a.need(), false) : !b.ok() ? new DuelCheck("target", b.need(), false) : DuelCheck.OK;
            } catch (Exception e) {
                log.warn("듀얼 1대1 확인 실패 - user: {}, {}", askerUserId, targetUserId, e);
                c = DuelCheck.ERROR;
            }
            done.accept(c);
        });
    }

    @Override
    public void play(String askId, long askerUserId, long targetUserId, Consumer<DuelPlayed> done) {
        executor.execute(() -> {
            DuelPlayed p;
            try {
                p = playNow(askId, askerUserId, targetUserId);
            } catch (Exception e) {
                log.warn("듀얼 1대1 판 계산 실패 - user: {}, {}", askerUserId, targetUserId, e);
                p = DuelPlayed.failed();
            }
            done.accept(p);
        });
    }

    /** 수락한 순간의 두 사람으로 한 판 (신청한 사람이 앞자리) */
    DuelPlayed playNow(String askId, long askerUserId, long targetUserId) throws Exception {
        DuelMatchBook.Ready a = book.ready(askerUserId);
        if (!a.ok()) return new DuelPlayed(null, null, "asker", a.need());
        DuelMatchBook.Ready b = book.ready(targetUserId);
        if (!b.ok()) return new DuelPlayed(null, null, "target", b.need());
        DuelMatchBook.Recorded r = book.record(DuelMatch.FRIENDLY, askerUserId, a.input(), targetUserId, b.input(), DuelMatchService.newSeed(), null);
        return new DuelPlayed(message(askId, r.forA()), message(askId, r.forB()), null, null);
    }

    /** duelMatch{id, …판 보기와 같은 모양} */
    static String message(String askId, MatchView v) throws Exception {
        ObjectNode n = JSON.createObjectNode().put("t", "duelMatch").put("id", askId);
        n.setAll((ObjectNode) JSON.valueToTree(v));
        return JSON.writeValueAsString(n);
    }
}
