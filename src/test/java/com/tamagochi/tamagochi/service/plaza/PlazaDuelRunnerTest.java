package com.tamagochi.tamagochi.service.plaza;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.duel.DuelMatchRepository;
import com.tamagochi.tamagochi.service.duel.DuelMatchBook;
import com.tamagochi.tamagochi.service.duel.DuelPvpTestSupport;
import com.tamagochi.tamagochi.service.plaza.PlazaService.DuelCheck;
import com.tamagochi.tamagochi.service.plaza.PlazaService.DuelPlayed;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 광장 1대1의 DB 쪽 (진짜 DB): 나갈 수 있는지, 수락한 순간 두 사람을 떠서 한 판을 남기고 두 사람에게 보낼 duelMatch 를 만든다.
 * 켜진 앱에서는 이 쪽이 광장에 붙는다.
 */
class PlazaDuelRunnerTest extends DuelPvpTestSupport {

    private static final ObjectMapper OM = new ObjectMapper();

    @Autowired DuelMatchBook book;
    @Autowired DuelMatchRepository matches;
    @Autowired ApplicationContext context;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private PlazaDuelRunner runner() {
        return new PlazaDuelRunner(book, new PlazaService(() -> 0L), executor);
    }

    @Test
    @DisplayName("켜진 앱에서는 광장에 붙어 있다")
    void installed() {
        assertThat(context.getBeansOfType(PlazaDuelRunner.class)).hasSize(1);
    }

    @Test
    @DisplayName("확인: 둘 다 되면 OK, 아니면 누가 무엇 때문에 못 나가는지")
    void check() throws Exception {
        User a = adult("ca", "꼬마"), b = child("cb", "콩"), egg = user("ce");
        pet(egg, EvolutionStage.EGG, "알");
        assertThat(check(a, b)).isEqualTo(DuelCheck.OK);
        assertThat(check(egg, b)).isEqualTo(new DuelCheck("asker", "EGG", false));
        assertThat(check(a, egg)).isEqualTo(new DuelCheck("target", "EGG", false));
    }

    private DuelCheck check(User x, User y) throws Exception {
        CompletableFuture<DuelCheck> f = new CompletableFuture<>();
        runner().check(x.getId(), y.getId(), f::complete);
        return f.get(10, TimeUnit.SECONDS);
    }

    @Test
    @DisplayName("수락: 한 판을 남기고 두 사람에게 각자 기준으로 가린 duelMatch")
    void play() throws Exception {
        User a = adult("pa", "꼬마"), b = child("pb", "콩");
        long before = matches.count();
        CompletableFuture<DuelPlayed> f = new CompletableFuture<>();
        runner().play("ask1", a.getId(), b.getId(), f::complete);
        DuelPlayed p = f.get(10, TimeUnit.SECONDS);
        assertThat(matches.count()).isEqualTo(before + 1);
        JsonNode ma = OM.readTree(p.forAsker()), mb = OM.readTree(p.forTarget());
        assertThat(ma.path("t").asText()).isEqualTo("duelMatch");
        assertThat(ma.path("id").asText()).isEqualTo("ask1");
        assertThat(ma.path("you").asInt()).isZero();
        assertThat(mb.path("you").asInt()).isEqualTo(1);
        assertThat(ma.path("matchId").asLong()).isEqualTo(mb.path("matchId").asLong());
        assertThat(ma.path("kind").asText()).isEqualTo("FRIENDLY");
        assertThat(ma.path("foe").path("petName").asText()).isEqualTo("콩");
        assertThat(ma.path("match").path("sides").get(1).path("plan").isNull()).isTrue();
        assertThat(mb.path("match").path("sides").get(0).path("plan").isNull()).isTrue();
        assertThat(ma.path("createdAt").isTextual()).isTrue();
        assertThat(ma.path("won").asBoolean()).isNotEqualTo(mb.path("won").asBoolean());
    }

    @Test
    @DisplayName("수락했는데 그사이 가방을 비웠으면 notReady (판을 남기지 않는다)")
    void playNotReady() throws Exception {
        User a = adult("na", "꼬마"), b = user("nb");
        pet(b, EvolutionStage.ADULT, "빈");
        long before = matches.count();
        DuelPlayed p = runner().playNow("ask2", a.getId(), b.getId());
        assertThat(p.forAsker()).isNull();
        assertThat(p.who()).isEqualTo("target");
        assertThat(p.need()).isEqualTo("BAG_NOT_READY");
        assertThat(matches.count()).isEqualTo(before);
    }
}
