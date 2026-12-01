package com.tamagochi.tamagochi.service.duel;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamagochi.tamagochi.domain.duel.DuelBag;
import com.tamagochi.tamagochi.domain.duel.engine.DuelRules;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionTrace;
import com.tamagochi.tamagochi.domain.tamagotchi.PetForm;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.duel.DuelBagRepository;
import com.tamagochi.tamagochi.repository.duel.DuelResultRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.PetFormRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.user.UserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 서버 판정 서비스 (API 없음): 한 사람의 판정 입력(끄적이 + 저장한 가방 · 작전)과 두 사람의 한 판.
 * DuelApiTest 와 같은 설정이라 스프링 문맥을 같이 쓴다. 아무것도 쓰지 않는지(가방 · 결과 표가 그대로인지)도 본다.
 */
@SpringBootTest(properties = {"tamagotchi.duel.enabled=true", "tamagotchi.sticker.enabled=true"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DuelMatchServiceTest {

    @MockitoBean @SuppressWarnings("unused") StringRedisTemplate redisTemplate;
    @MockitoSpyBean DuelResultRepository results;

    @Autowired DuelMatchService service;
    @Autowired UserService userService;
    @Autowired TamagotchiRepository pets;
    @Autowired PetFormRepository forms;
    @Autowired DuelBagRepository bags;

    private User user(String tag) {
        return userService.createUser("toss_match_" + tag + "_" + System.nanoTime(), "판정");
    }

    private Tamagotchi pet(User owner, EvolutionStage stage, String name) {
        return pets.save(Tamagotchi.builder().user(owner).name(name).evolutionStage(stage).hunger(30).strength(60)
                .level(31).exp(0).stageStartLevel(26).weightDg(400).might(170).faction("ns").build());
    }

    private void form(User owner, Tamagotchi p, EvolutionStage from, EvolutionStage to, String ink, double roll, double pick) {
        EvolutionTrace t = new EvolutionTrace(from, to, p.getPublicId(), ink, null, null,
                8, 3, 1, 6, 10, true, false, 61, 230, 55, 80, 0, 4, "ns", false, 0, 4, 2);
        forms.save(new PetForm(owner.getId(), t, "LEGEND", "snowfield", roll, pick, LocalDateTime.of(2026, 12, 1, 20, 0)));
    }

    private void bag(User owner, Tamagotchi p, List<String> pockets, String plan) {
        DuelBag b = new DuelBag(owner.getId(), p.getPublicId(), LocalDateTime.now());
        b.replace(pockets, plan, LocalDateTime.now());
        bags.saveAndFlush(b);
    }

    @Test
    @DisplayName("끄적이 + 가방 + 작전 → 판정 입력, 두 사람으로 한 판 (같은 판 번호면 같은 결과)")
    void entrantAndPlay() throws Exception {
        User a = user("a"), b = user("b");
        Tamagotchi pa = pet(a, EvolutionStage.ADULT, "꼬마");
        form(a, pa, EvolutionStage.BABY, EvolutionStage.CHILD, "hedgehog", 0.1, 0.9);
        form(a, pa, EvolutionStage.CHILD, EvolutionStage.ADULT, "red-dragon", 0.2, 0.3);
        bag(a, pa, List.of("border", "scribble", "skB", "shadow", "lastStand"), "save");
        Tamagotchi pb = pet(b, EvolutionStage.CHILD, "콩");
        form(b, pb, EvolutionStage.BABY, EvolutionStage.CHILD, "sea-turtle", 0.05, 0.7);
        bag(b, pb, List.of("giant", "curse", "stC", "sip", "bet"), "counter");
        long bagRows = bags.count(), resultRows = results.count();

        DuelMatchService.Entrant ea = service.entrant(a), eb = service.entrant(b);
        assertThat(ea.ready()).isTrue();
        assertThat(ea.name()).isEqualTo("꼬마");
        assertThat(ea.grown()).isEqualTo(2);
        assertThat(ea.player().deck()).containsExactly("border", "scribble", "skB", "shadow", "lastStand");
        assertThat(ea.player().plan()).isEqualTo("save");
        assertThat(ea.player().fx().get(2)).isNotNull(); // 전설 잉크 · 운 0.2 → 붙는다
        assertThat(eb.ready()).isTrue();
        assertThat(eb.grown()).isEqualTo(1);

        DuelMatchService.Outcome o1 = service.play(ea, eb, 4242), o2 = service.play(ea, eb, 4242);
        assertThat(o1.rule()).isEqualTo(DuelRules.RULE_VERSION);
        assertThat(o1.winner()).isIn(0, 1);
        assertThat(o1.turns()).isPositive();
        assertThat(o1.match().turns()).hasSize(o1.turns());
        assertThat(o1.match().sides().get(0).name()).isEqualTo("꼬마");
        ObjectMapper om = new ObjectMapper();
        assertThat(om.writeValueAsString(o1)).isEqualTo(om.writeValueAsString(o2));
        // 아무것도 쓰지 않는다
        assertThat(bags.count()).isEqualTo(bagRows);
        assertThat(results.count()).isEqualTo(resultRows);
    }

    @Test
    @DisplayName("못 나가는 까닭: 끄적이 없음 · 알 · 가방이 덜 참 (기록이 없는 모습은 잉크 없음으로 나간다)")
    void notReady() {
        User none = user("none");
        assertThat(service.entrant(none).why()).isEqualTo("NO_PET");

        User egg = user("egg");
        pet(egg, EvolutionStage.EGG, "알");
        assertThat(service.entrant(egg).why()).isEqualTo("EGG");

        User half = user("half");
        Tamagotchi ph = pet(half, EvolutionStage.ADULT, "반");
        assertThat(service.entrant(half).why()).isEqualTo("BAG_NOT_READY"); // 가방을 저장한 적이 없다
        bag(half, ph, Arrays.asList("border", null, "skB", "shadow", "lastStand"), "allin");
        DuelMatchService.Entrant e = service.entrant(half);
        assertThat(e.ready()).isFalse();
        assertThat(e.why()).isEqualTo("BAG_NOT_READY");
        assertThatThrownBy(() -> service.play(e, e, 1)).isInstanceOf(IllegalArgumentException.class);

        User old = user("old");
        Tamagotchi po = pet(old, EvolutionStage.ADULT, "옛");
        bag(old, po, List.of("border", "scribble", "skB", "shadow", "lastStand"), null);
        DuelMatchService.Entrant eo = service.entrant(old);
        assertThat(eo.ready()).isTrue();
        assertThat(eo.player().plan()).isEqualTo("allin");
        assertThat(eo.player().sv().get(2).A()).isEqualTo(78); // 잉크 없음 = 완성작 기본 숫자
        assertThat(eo.player().fx()).containsExactly(null, null, null);
    }
}
