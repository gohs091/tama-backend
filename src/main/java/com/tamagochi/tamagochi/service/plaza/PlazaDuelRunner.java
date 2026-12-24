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

    DuelPlayed playNow(String askId, long askerUserId, long targetUserId) throws Exception {
        DuelMatchBook.Ready a = book.ready(askerUserId);
        if (!a.ok()) return new DuelPlayed(null, null, "asker", a.need());
        DuelMatchBook.Ready b = book.ready(targetUserId);
        if (!b.ok()) return new DuelPlayed(null, null, "target", b.need());
        DuelMatchBook.Recorded r = book.record(DuelMatch.FRIENDLY, askerUserId, a.input(), targetUserId, b.input(), DuelMatchService.newSeed(), null);
        return new DuelPlayed(message(askId, r.forA()), message(askId, r.forB()), null, null);
    }

    static String message(String askId, MatchView v) throws Exception {
        ObjectNode n = JSON.createObjectNode().put("t", "duelMatch").put("id", askId);
        n.setAll((ObjectNode) JSON.valueToTree(v));
        return JSON.writeValueAsString(n);
    }
}
