package com.tamagochi.tamagochi.service.duel;

import com.tamagochi.tamagochi.domain.duel.DuelBag;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 사람끼리 듀얼(광장 1대1 · 대회) 테스트의 바탕: 듀얼과 스티커를 켠 앱(메모리 DB). DuelMatchServiceTest 와 같은 설정이라 스프링 문맥을 같이 쓴다.
 * 1대1 · 대회 스위치는 application.yml 의 로컬 · 테스트 기본(켬)이다.
 */
@SpringBootTest(properties = {"tamagotchi.duel.enabled=true", "tamagotchi.sticker.enabled=true"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class DuelPvpTestSupport {

    @MockitoBean @SuppressWarnings("unused") protected StringRedisTemplate redisTemplate;
    @MockitoSpyBean protected DuelResultRepository results;

    @Autowired protected UserService userService;
    @Autowired protected TamagotchiRepository pets;
    @Autowired protected PetFormRepository forms;
    @Autowired protected DuelBagRepository bags;

    public static final List<String> BAG_ADULT = List.of("border", "scribble", "skB", "shadow", "lastStand");
    public static final List<String> BAG_CHILD = List.of("giant", "curse", "stC", "sip", "bet");

    protected User user(String tag) {
        return userService.createUser("toss_pvp_" + tag + "_" + System.nanoTime(), "닉" + tag);
    }

    protected Tamagotchi pet(User owner, EvolutionStage stage, String name) {
        return pets.save(Tamagotchi.builder().user(owner).name(name).evolutionStage(stage).hunger(30).strength(60)
                .level(31).exp(0).stageStartLevel(26).weightDg(400).might(170).faction("ns").build());
    }

    protected void form(User owner, Tamagotchi p, EvolutionStage from, EvolutionStage to, String ink, double roll, double pick) {
        EvolutionTrace t = new EvolutionTrace(from, to, p.getPublicId(), ink, null, null,
                8, 3, 1, 6, 10, true, false, 61, 230, 55, 80, 0, 4, "ns", false, 0, 4, 2);
        forms.save(new PetForm(owner.getId(), t, "LEGEND", "snowfield", roll, pick, LocalDateTime.of(2026, 12, 1, 20, 0)));
    }

    protected void bag(User owner, Tamagotchi p, List<String> pockets, String plan) {
        DuelBag b = bags.findByPetPublicId(p.getPublicId()).orElseGet(() -> new DuelBag(owner.getId(), p.getPublicId(), LocalDateTime.now()));
        b.replace(pockets, plan, LocalDateTime.now());
        bags.saveAndFlush(b);
    }

    /** 완성작 + 가방 (나갈 수 있다) */
    protected User adult(String tag, String name) {
        User u = user(tag);
        Tamagotchi p = pet(u, EvolutionStage.ADULT, name);
        form(u, p, EvolutionStage.BABY, EvolutionStage.CHILD, "hedgehog", 0.1, 0.9);
        form(u, p, EvolutionStage.CHILD, EvolutionStage.ADULT, "red-dragon", 0.2, 0.3);
        bag(u, p, BAG_ADULT, "save");
        return u;
    }

    /** 스케치 + 가방 (나갈 수 있다) */
    protected User child(String tag, String name) {
        User u = user(tag);
        Tamagotchi p = pet(u, EvolutionStage.CHILD, name);
        form(u, p, EvolutionStage.BABY, EvolutionStage.CHILD, "sea-turtle", 0.05, 0.7);
        bag(u, p, BAG_CHILD, "counter");
        return u;
    }
}
