package com.tamagochi.tamagochi.service.invasion;

import com.tamagochi.tamagochi.domain.invasion.InvasionRules;
import com.tamagochi.tamagochi.domain.invasion.InvasionState;
import com.tamagochi.tamagochi.domain.owndoodle.OwnDoodle;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.invasion.InvasionStateRepository;
import com.tamagochi.tamagochi.repository.point.PointWalletRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
import com.tamagochi.tamagochi.service.economy.EconomyTestClock;
import com.tamagochi.tamagochi.service.invasion.InvasionViews.Fight;
import com.tamagochi.tamagochi.service.invasion.InvasionViews.Home;
import com.tamagochi.tamagochi.service.tamagotchi.TamagotchiService;
import com.tamagochi.tamagochi.service.user.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class InvasionServiceTest {

    @MockitoBean
    @SuppressWarnings("unused")
    StringRedisTemplate redisTemplate;

    @Autowired InvasionService service;
    @Autowired InvasionRules rules;
    @Autowired InvasionStateRepository states;
    @Autowired com.tamagochi.tamagochi.repository.owndoodle.OwnDoodleRepository ownDoodles;
    @Autowired UserService userService;
    @Autowired TamagotchiRepository pets;
    @Autowired TamagotchiService tamagotchiService;
    @Autowired PointWalletRepository wallets;
    @Autowired MockMvc mvc;
    @Autowired AuthTokenService tokens;

    private final EconomyTestClock clock = new EconomyTestClock();
    private Clock before;
    private int intervalBefore;
    private static final int MASH = 99;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenReturn(true);
        before = service.clock();
        intervalBefore = service.interval();
        service.useClock(clock);
        clock.setKst("2026-12-04T10:00:00");
    }

    @AfterEach
    void restoreClock() {
        service.useClock(before);
        service.useInterval(intervalBefore);
    }

    private User starter(String tag, EvolutionStage stage, String starterId) {
        User u = userService.createUser("toss_inv_" + tag + "_" + System.nanoTime(), "침" + tag);
        pets.save(Tamagotchi.builder().user(u).name("끄적이").evolutionStage(stage).starterId(starterId).eggSince(LocalDateTime.now()).hunger(50).strength(50).build());
        return u;
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    private long ms(LocalDateTime at) {
        return at.atZone(EconomyTestClock.SEOUL).toInstant().toEpochMilli();
    }

    private Home bout(User u, int taps) {
        Home h = service.home(u);
        if (ms(now()) < h.nextAt()) clock.now = java.time.Instant.ofEpochMilli(h.nextAt());
        service.fight(u);
        clock.plusSeconds(9);
        return service.finish(u, taps);
    }

    private void weak(User u) {
        service.devCondition(u, null, 0);
    }

    private static List<String> ids(List<InvasionRules.Card> cards) {
        return cards.stream().map(InvasionRules.Card::id).toList();
    }

    @Test
    @DisplayName("침공이 없는 사람: 알 · 그려서 키우던 끄적이(스타팅도 나만의 끄적이도 아닌) · 끄적이 없음은 INVASION_NOT_READY (줄도 만들지 않는다)")
    void notReady() {
        User egg = starter("egg", EvolutionStage.EGG, "rabbit");
        User drawn = starter("drawn", EvolutionStage.ADULT, null);
        User none = userService.createUser("toss_inv_none_" + System.nanoTime(), "없음");
        for (User u : List.of(egg, drawn, none)) {
            assertThatThrownBy(() -> service.home(u)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "INVASION_NOT_READY");
            assertThat(states.existsByUserId(u.getId())).isFalse();
        }
    }

    @Test
    @DisplayName("한 바퀴: 처음 카드 두 장 · 2시간 뒤 수거부 인턴 → 시각 전에는 못 맞선다 → 맞서기 → 끝내기 → 세 장 중 한 장 → 다시 기다림(영업부 인턴: 직급마다 부서 셋이 한 번씩)")
    void defendAndPick() {
        User u = starter("adult", EvolutionStage.ADULT, "rabbit");
        Home h = service.home(u);
        assertThat(h.starter()).isEqualTo("rabbit");
        assertThat(h.stage()).isEqualTo(2);
        assertThat(h.phase()).isEqualTo("wait");
        assertThat(ids(h.cards())).containsExactly("blade", "hold");
        assertThat(h.cards()).allMatch(c -> c.plus() > 0 && !c.name().isBlank());
        assertThat(h.nextAt()).isEqualTo(ms(now().plusHours(2)));
        assertThat(h).extracting(Home::wins, Home::dept, Home::deptId, Home::rank, Home::foeStage, Home::canPostpone, Home::fighting)
                .containsExactly(0, "수거부", "pickup", "인턴", 0, false, false);
        assertThat(h.quests()).hasSize(8).allMatch(q -> !q.claimed());

        assertThatThrownBy(() -> service.fight(u)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "INVASION_NOT_DUE");
        assertThat(service.finish(u, MASH).phase()).isEqualTo("wait");

        clock.plusSeconds(7200);
        Fight f = service.fight(u);
        assertThat(f.foeTag()).isEqualTo("카트리지 수거부 인턴");
        assertThat(f.foe().deptId()).isEqualTo("pickup");
        assertThat(f.base()).containsExactly(85, 26);
        assertThat(f.cards()).extracting(InvasionRules.Card::plus).containsExactly(7, 11);
        assertThat(f.foeCards()).hasSize(1);
        assertThat(f).extracting(Fight::stage, Fight::foeStage, Fight::windowMs, Fight::fullTaps).containsExactly(2, 0, 6000, 18);
        assertThat(f.skills()).extracting(s -> s.name()).containsExactly("분홍 검기", "강제 수거");
        assertThat(service.home(u).fighting()).isTrue();

        clock.plusSeconds(9);
        Home won = service.finish(u, MASH);
        assertThat(won.phase()).isEqualTo("pick");
        assertThat(won.fighting()).isFalse();
        assertThat(won.offer()).hasSize(3).allMatch(c -> c.plus() > 0);
        assertThat(ids(won.offer())).doesNotContain("blade", "hold");
        assertThat(service.finish(u, 0).phase()).isEqualTo("pick");
        assertThat(ids(service.home(u).offer())).isEqualTo(ids(won.offer()));
        assertThat(service.pick(u, "없는카드").phase()).isEqualTo("pick");

        Home next = service.pick(u, won.offer().get(1).id());
        assertThat(next.phase()).isEqualTo("wait");
        assertThat(next.wins()).isEqualTo(1);
        assertThat(next.rank()).isEqualTo("인턴");
        assertThat(next.deptId()).isEqualTo("sales");
        assertThat(next.bossIn()).isEqualTo(20);
        assertThat(next.foeStage()).isEqualTo(0);
        assertThat(ids(next.cards())).containsExactly("blade", "hold", won.offer().get(1).id());
        assertThat(next.nextAt()).isEqualTo(ms(now().plusHours(2)));
        assertThat(next.quests()).filteredOn(q -> List.of("first", "sketch", "adult", "perfect").contains(q.id())).allMatch(q -> q.value() == q.goal());
    }

    @Test
    @DisplayName("두드린 만큼만: 아픈 낙서(21)는 수거부 인턴(30)을 응원 없이는 못 이기고 다 터뜨리면 이긴다. 판이 열리자마자 온 끝내기는 두드릴 시간이 없었던 것이다")
    void tapsDecide() {
        User idle = starter("idle", EvolutionStage.BABY, "rabbit"), mash = starter("mash", EvolutionStage.BABY, "rabbit"), huge = starter("huge", EvolutionStage.BABY, "rabbit");
        for (User w : List.of(idle, mash, huge)) weak(w);
        assertThat(bout(idle, 0).phase()).isEqualTo("captured");
        assertThat(bout(mash, MASH).phase()).isEqualTo("pick");
        assertThat(bout(huge, Integer.MAX_VALUE).phase()).isEqualTo("pick");
        User fast = starter("fast", EvolutionStage.BABY, "rabbit");
        weak(fast);
        service.home(fast);
        clock.plusSeconds(7200);
        service.fight(fast);
        assertThat(service.finish(fast, MASH).phase()).isEqualTo("captured");
    }

    @Test
    @DisplayName("끝내지 않은 판: 곧 다시 맞서기를 누르면 같은 판이 이어지고, 2분이 지나도록 끝내지 않으면 한 번도 안 두드린 것으로 결판난다")
    void leftFight() {
        User u = starter("left", EvolutionStage.BABY, "rabbit");
        service.home(u);
        weak(u);
        clock.plusSeconds(7200);
        Fight f = service.fight(u);
        clock.plusSeconds(60);
        Home h = service.home(u);
        assertThat(h.phase()).isEqualTo("wait");
        assertThat(h.fighting()).isTrue();
        assertThat(h.canPostpone()).isFalse();
        assertThat(service.postpone(u).nextAt()).isEqualTo(h.nextAt());
        assertThat(service.fight(u)).isEqualTo(f);
        clock.plusSeconds(61);
        Home gone = service.home(u);
        assertThat(gone.phase()).isEqualTo("captured");
        assertThat(gone.notice()).isEqualTo("left_lost");
        assertThat(service.home(u).notice()).isEqualTo("left_lost");
        assertThat(service.ackNotice(u).notice()).isNull();
        assertThat(service.home(u).notice()).isNull();
        assertThat(service.ackNotice(u).phase()).isEqualTo("captured");
    }

    @Test
    @DisplayName("알림: 끝까지 맞선 판 · 처음 침공을 받는 사람 · 잡혀간 뒤 다시 시작에는 없다. 응원 없이도 이기는 판을 두고 나가면 '지켜 냈다'고 알린다")
    void noticeOnlyForUnseen() {
        User u = starter("ntc", EvolutionStage.BABY, "rabbit");
        assertThat(service.home(u).notice()).isNull();
        Home cap = capture(u);
        assertThat(cap.notice()).isNull();
        assertThat(service.restart(u, "tiger").notice()).isNull();
        tamagotchiService.forceEvolve(u);
        assertThat(service.home(u).notice()).isNull();

        User strong = starter("ntcw", EvolutionStage.ADULT, "rabbit");
        Home h = service.home(strong);
        clock.now = java.time.Instant.ofEpochMilli(h.nextAt());
        service.fight(strong);
        clock.plusSeconds(121);
        Home won = service.home(strong);
        assertThat(won.phase()).isEqualTo("pick");
        assertThat(won.notice()).isEqualTo("left_won");
        assertThat(service.pick(strong, won.offer().get(0).id()).notice()).isEqualTo("left_won");
        assertThat(service.ackNotice(strong).notice()).isNull();

        User b = starter("ntcb", EvolutionStage.BABY, "rabbit");
        service.home(b);
        weak(b);
        service.rush(b, true);
        service.fight(b, true);
        clock.plusSeconds(121);
        Home after = service.home(b);
        assertThat(after.phase()).isEqualTo("wait");
        assertThat(after.notice()).isIn("left_bonus_lost", "left_bonus_won");
        assertThat(service.ackNotice(b).notice()).isNull();
    }

    @Test
    @DisplayName("되사 오기: 잡혀간 나만의 끄적이를 잉크로 사 오면 그 아이가 낙서(새 알)부터 다시 시작하고, 닿았던 단계까지 진화 값이 싸진다. 잉크가 모자라면 거절하고 값은 한 번만 받는다. 낙서 스타팅은 되사 올 것이 없다")
    void buyBack() {
        User npc = starter("buy-npc", EvolutionStage.BABY, "rabbit");
        assertThat(service.buyBackPrice(npc)).isNull();
        weak(npc);
        assertThat(capture(npc).phase()).isEqualTo("captured");
        assertThat(service.buyBackPrice(npc)).isNull();
        assertThatThrownBy(() -> service.buyBack(npc, "red")).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "INVASION_NOT_CAPTURED");
        User grownNpc = starter("buy-npc-grown", EvolutionStage.CHILD, "rabbit");
        weak(grownNpc);
        assertThat(capture(grownNpc).phase()).isEqualTo("captured");
        assertThat(service.buyBackPrice(grownNpc)).isNull();

        User u = starter("buy", EvolutionStage.EGG, null);
        OwnDoodle mine = readyDoodle(u);
        Tamagotchi pet = pets.findActiveByUserId(u.getId()).orElseThrow();
        pet.adoptOwnDoodle(mine);
        pets.save(pet);
        tamagotchiService.forceEvolve(u);
        tamagotchiService.forceEvolve(u);
        String key = "own:" + mine.getPublicId();
        assertThat(service.home(u).stage()).isEqualTo(1);
        weak(u);
        assertThat(capture(u).phase()).isEqualTo("captured");
        String capturedPet = pets.findActiveByUserId(u.getId()).orElseThrow().getPublicId();

        var price = service.buyBackPrice(u);
        assertThat(price).isEqualTo(com.tamagochi.tamagochi.domain.invasion.BuyBackPrice.of(EvolutionStage.CHILD));

        var wallet = wallets.findByUserId(u.getId()).orElseThrow();
        wallet.use(wallet.getBalance());
        wallets.save(wallet);
        assertThatThrownBy(() -> service.buyBack(u, "black")).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "NOT_ENOUGH_INK");
        assertThatThrownBy(() -> service.buyBack(u, "red")).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "NOT_ENOUGH_RED_INK");
        assertThat(service.home(u).phase()).isEqualTo("captured");
        assertThat(pets.findActiveByUserId(u.getId()).orElseThrow().getPublicId()).isEqualTo(capturedPet);

        wallet = wallets.findByUserId(u.getId()).orElseThrow();
        wallet.chargeRedInk(price.red() + 3);
        wallets.save(wallet);
        Home back = service.buyBack(u, "red");
        assertThat(back.starter()).isEqualTo(key);
        assertThat(back.wins()).isZero();
        Tamagotchi egg = pets.findActiveByUserId(u.getId()).orElseThrow();
        assertThat(egg.getPublicId()).isNotEqualTo(capturedPet);
        assertThat(egg.getEvolutionStage()).isEqualTo(EvolutionStage.EGG);
        assertThat(egg.getOwnDoodleId()).isEqualTo(mine.getPublicId());
        int child = com.tamagochi.tamagochi.domain.tamagotchi.EvolutionRules.evolveInk(EvolutionStage.CHILD);
        assertThat(egg.evolveInk(EvolutionStage.CHILD)).isEqualTo(child * Tamagotchi.CHEAP_EVOLVE_PERCENT / 100);
        assertThat(egg.evolveInk(EvolutionStage.ADULT)).isEqualTo(com.tamagochi.tamagochi.domain.tamagotchi.EvolutionRules.evolveInk(EvolutionStage.ADULT));
        assertThat(wallets.findByUserId(u.getId()).orElseThrow().redInkBalance()).isEqualTo(3);
        assertThatThrownBy(() -> service.buyBack(u, "red")).isInstanceOf(CodedException.class);
        assertThat(wallets.findByUserId(u.getId()).orElseThrow().redInkBalance()).isEqualTo(3);
    }

    @Test
    @DisplayName("잡혀감 → 별 → 패시브 → 다시 시작: 끄적이는 고른 스타팅의 새 알이 되고, 카드 · 지켜 낸 횟수는 처음으로, 별 · 패시브는 남는다. 시계는 깨어난 뒤부터")
    void capturedAndRestart() {
        User u = starter("cap", EvolutionStage.BABY, "rabbit");
        assertThatThrownBy(() -> service.restart(u, "tiger")).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "INVASION_NOT_CAPTURED");
        String oldPet = pets.findActiveByUserId(u.getId()).orElseThrow().getPublicId();

        weak(u);
        Home cap = bout(u, 0);
        assertThat(cap.phase()).isEqualTo("captured");
        assertThat(cap.gained()).isEqualTo(1);
        assertThat(cap.stars()).isEqualTo(1);
        assertThat(service.home(u).phase()).isEqualTo("captured");
        assertThatThrownBy(() -> service.fight(u)).isInstanceOf(CodedException.class);

        assertThat(service.learn(u, "vigor").passives()).isEmpty();
        Home learned = service.learn(u, "tough");
        assertThat(learned.stars()).isZero();
        assertThat(learned.passives()).containsEntry("tough", 1);
        assertThat(service.learn(u, "tough").passives()).containsEntry("tough", 1);
        assertThat(service.unlearn(u).stars()).isEqualTo(1);
        service.learn(u, "kit");
        assertThatThrownBy(() -> service.restart(u, "dragon")).isInstanceOf(IllegalArgumentException.class);

        Home again = service.restart(u, "tiger");
        assertThat(again).extracting(Home::starter, Home::phase, Home::wins, Home::stage, Home::gained, Home::stars).containsExactly("tiger", "wait", 0, 0, 0, 0);
        assertThat(again.passives()).containsEntry("kit", 1);
        assertThat(ids(again.cards())).containsExactly("blade", "hold", "shadow");
        Tamagotchi egg = pets.findActiveByUserId(u.getId()).orElseThrow();
        assertThat(egg.getEvolutionStage()).isEqualTo(EvolutionStage.EGG);
        assertThat(egg.getStarterId()).isEqualTo("tiger");
        assertThat(egg.getPublicId()).isNotEqualTo(oldPet);
        assertThat(again.quests()).filteredOn(q -> q.id().equals("passive")).allMatch(q -> q.value() == 1);

        assertThatThrownBy(() -> service.home(u)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "INVASION_NOT_READY");
        clock.plusSeconds(3 * 3600);
        tamagotchiService.forceEvolve(u);
        Home awake = service.home(u);
        assertThat(awake.phase()).isEqualTo("wait");
        assertThat(awake.nextAt()).isEqualTo(ms(now().plusHours(2)));
        assertThat(awake.dept()).isNotBlank();
        InvasionState row = states.findByUserId(u.getId()).orElseThrow();
        assertThat(row.getRuns()).isEqualTo(1);
        assertThat(row.getPetPublicId()).isEqualTo(egg.getPublicId());
    }

    private void toBoss(User u, boolean fed) {
        service.home(u);
        int w = 0;
        while (!rules.isBoss(w)) w++;
        InvasionState s = states.findByUserId(u.getId()).orElseThrow();
        org.springframework.test.util.ReflectionTestUtils.setField(s, "wins", w);
        states.save(s);
        if (fed) service.devCondition(u, 100_000, 100);
    }

    @Test
    @DisplayName("1부의 끝: 사장을 처음 이긴 스타팅은 쓰러진다(fallen · 결과 boss · 별). 2부가 열리고 첫 그림은 값이 없다. 남은 알에서는 그린 끄적이로만 다시 시작한다. 지면 여느 침공처럼 잡혀간다")
    void bossEnding() {
        User lose = starter("bosslose", EvolutionStage.ADULT, "rabbit");
        toBoss(lose, false);
        Home lost = bout(lose, 0);
        assertThat(lost.phase()).isEqualTo("captured");
        assertThat(lost.bossBeaten()).isFalse();

        User u = starter("boss", EvolutionStage.ADULT, "rabbit");
        assertThat(service.home(u)).extracting(Home::bossBeaten, Home::freeDraw).containsExactly(false, false);
        toBoss(u, true);
        assertThat(service.home(u).rank()).isEqualTo("사장");
        Home h = service.home(u);
        clock.now = java.time.Instant.ofEpochMilli(h.nextAt());
        assertThat(service.fight(u).foe().name()).isEqualTo("사장");
        clock.plusSeconds(9);
        Home end = service.finish(u, MASH);
        assertThat(end.phase()).isEqualTo("fallen");
        assertThat(end.result().kind()).isEqualTo("boss");
        assertThat(end.result().won()).isTrue();
        assertThat(end.offer()).isEmpty();
        assertThat(end.gained()).isPositive();
        assertThat(end).extracting(Home::bossBeaten, Home::freeDraw).containsExactly(true, true);
        assertThat(service.home(u).phase()).isEqualTo("fallen");
        assertThatThrownBy(() -> service.fight(u)).isInstanceOf(CodedException.class);
        assertThatThrownBy(() -> service.restart(u, "tiger")).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "INVASION_DRAW_FIRST");

        OwnDoodle drawn = readyDoodle(u);
        Home again = service.restart(u, "own:" + drawn.getPublicId());
        assertThat(again).extracting(Home::phase, Home::wins, Home::bossBeaten, Home::freeDraw).containsExactly("wait", 0, true, false);
        assertThat(pets.findActiveByUserId(u.getId()).orElseThrow().getOwnDoodleId()).isEqualTo(drawn.getPublicId());
        assertThat(states.findByUserId(u.getId()).orElseThrow().getBossBeatenAt()).isNotNull();
    }

    private Home capture(User u) {
        for (int i = 0; i < 40; i++) {
            Home h = bout(u, 0);
            if ("captured".equals(h.phase())) return h;
            if ("pick".equals(h.phase())) service.pick(u, h.offer().get(0).id());
        }
        throw new AssertionError("마흔 판을 안 두드렸는데도 잡혀가지 않았다");
    }

    private OwnDoodle readyDoodle(User u) {
        OwnDoodle d = OwnDoodle.bought(u.getId(), "req-" + System.nanoTime(), null, "강아지", 27, LocalDateTime.now());
        for (String slot : OwnDoodle.SLOTS) d.keep(slot, "public/pets/" + d.getPublicId() + "/" + slot + ".abcd1234.png");
        for (String stage : OwnDoodle.STAGES) d.keepFacing(stage, "right");
        d.ready(LocalDateTime.now());
        return ownDoodles.save(d);
    }

    @Test
    @DisplayName("나만의 끄적이도 침공을 받는다: 홈은 own:<보관함 id> 로 알려 주고, 잡혀간 뒤 그 끄적이로(또는 스타팅으로) 다시 시작할 수 있다. 남의 것 · 그리는 중인 것은 거절하고 지금 끄적이를 건드리지 않는다")
    void ownDoodleRun() {
        User u = starter("own", EvolutionStage.EGG, null);
        OwnDoodle mine = readyDoodle(u);
        Tamagotchi pet = pets.findActiveByUserId(u.getId()).orElseThrow();
        pet.adoptOwnDoodle(mine);
        pets.save(pet);
        assertThatThrownBy(() -> service.home(u)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "INVASION_NOT_READY");
        tamagotchiService.forceEvolve(u);

        String key = "own:" + mine.getPublicId();
        Home h = service.home(u);
        assertThat(h).extracting(Home::starter, Home::phase, Home::wins, Home::stage).containsExactly(key, "wait", 0, 0);
        assertThat(h.cards()).isNotEmpty();
        clock.now = java.time.Instant.ofEpochMilli(h.nextAt());
        assertThat(service.fight(u).skills()).hasSize(2);
        clock.plusSeconds(9);
        assertThat(service.finish(u, MASH).phase()).isEqualTo("pick");
        Home picked = service.pick(u, service.home(u).offer().get(0).id());
        assertThat(picked.wins()).isEqualTo(1);

        Home cap = bout(u, 0);
        assertThat(cap.phase()).isEqualTo("captured");
        String captured = pets.findActiveByUserId(u.getId()).orElseThrow().getPublicId();

        User other = userService.createUser("toss_inv_other_" + System.nanoTime(), "남");
        OwnDoodle theirs = readyDoodle(other);
        OwnDoodle painting = ownDoodles.save(OwnDoodle.bought(u.getId(), "req-p-" + System.nanoTime(), null, null, 27, LocalDateTime.now()));
        for (String bad : List.of("own:" + theirs.getPublicId(), "own:nope")) {
            assertThatThrownBy(() -> service.restart(u, bad)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "OWN_DOODLE_NOT_FOUND");
        }
        assertThatThrownBy(() -> service.restart(u, "own:" + painting.getPublicId())).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "OWN_DOODLE_NOT_READY");
        assertThat(pets.findActiveByUserId(u.getId()).orElseThrow().getPublicId()).isEqualTo(captured);
        assertThat(service.home(u).phase()).isEqualTo("captured");

        Home again = service.restart(u, key);
        assertThat(again).extracting(Home::starter, Home::phase, Home::wins, Home::stage, Home::stars).containsExactly(key, "wait", 0, 0, cap.stars());
        Tamagotchi egg = pets.findActiveByUserId(u.getId()).orElseThrow();
        assertThat(egg.getEvolutionStage()).isEqualTo(EvolutionStage.EGG);
        assertThat(egg.getOwnDoodleId()).isEqualTo(mine.getPublicId());
        assertThat(egg.getStarterId()).isNull();
        assertThat(egg.getPublicId()).isNotEqualTo(captured);
        tamagotchiService.forceEvolve(u);
        assertThat(service.home(u).starter()).isEqualTo(key);

        capture(u);
        assertThat(service.restart(u, "tiger").starter()).isEqualTo("tiger");
        assertThat(pets.findActiveByUserId(u.getId()).orElseThrow().getOwnDoodleId()).isNull();
        tamagotchiService.forceEvolve(u);
        capture(u);
        assertThat(service.restart(u, key).starter()).isEqualTo(key);
        InvasionState row = states.findByUserId(u.getId()).orElseThrow();
        assertThat(row.getStarterId()).isNull();
        assertThat(row.getOwnDoodleId()).isEqualTo(mine.getPublicId());
    }

    @Test
    @DisplayName("끄적이가 다른 길로 바뀌어도(새 알 → 다른 스타팅) 그 아이의 기록으로 새로 시작하고 별은 남는다")
    void petChanged() {
        User u = starter("chg", EvolutionStage.BABY, "rabbit");
        Home cap = bout(u, 0);
        tamagotchiService.reset(u);
        tamagotchiService.adoptStarter(u, "tiger");
        tamagotchiService.forceEvolve(u);
        Home h = service.home(u);
        assertThat(h).extracting(Home::starter, Home::phase, Home::wins, Home::stars).containsExactly("tiger", "wait", 0, cap.stars());
        assertThat(h.notice()).isEqualTo("new_pet");
        assertThat(service.ackNotice(u).notice()).isNull();
    }

    @Test
    @DisplayName("미루기: 침공 30분 전부터, 한 침공에 한 번만 1시간. 지킨 뒤 다음 침공은 다시 미룰 수 있다")
    void postpone() {
        clock.setKst("2026-12-04T12:00:00");
        User u = starter("post", EvolutionStage.ADULT, "rabbit");
        Home h = service.home(u);
        assertThat(h.canPostpone()).isFalse();
        assertThat(service.postpone(u).nextAt()).isEqualTo(h.nextAt());
        clock.setKst("2026-12-04T13:40:00");
        assertThat(service.home(u).canPostpone()).isTrue();
        Home p = service.postpone(u);
        assertThat(p.nextAt()).isEqualTo(ms(LocalDateTime.of(2026, 12, 4, 15, 0)));
        assertThat(p.canPostpone()).isFalse();
        clock.setKst("2026-12-04T14:50:00");
        assertThat(service.postpone(u).nextAt()).isEqualTo(p.nextAt());
        clock.setKst("2026-12-04T15:05:00");
        Home won = bout(u, MASH);
        Home next = service.pick(u, won.offer().get(0).id());
        clock.now = java.time.Instant.ofEpochMilli(next.nextAt());
        assertThat(service.home(u).canPostpone()).isTrue();
        assertThat(service.postpone(u).nextAt()).isEqualTo(next.nextAt() + 3_600_000);
    }

    @Test
    @DisplayName("밤(11시 ~ 아침 8시)에는 오지 않는다: 밤에 걸리면 아침 8시로. 미뤄서 밤이 되어도 같다")
    void quietHours() {
        clock.setKst("2026-12-04T21:30:00");
        User u = starter("night", EvolutionStage.ADULT, "rabbit");
        long morning = ms(LocalDateTime.of(2026, 12, 5, 8, 0));
        assertThat(service.home(u).nextAt()).isEqualTo(morning);
        clock.setKst("2026-12-05T07:45:00");
        assertThat(service.postpone(u).nextAt()).isEqualTo(ms(LocalDateTime.of(2026, 12, 5, 9, 0)));
    }

    @Test
    @DisplayName("퀘스트 보상: 다 찬 것만 한 번 받고 검은 잉크가 들어온다")
    void claim() {
        User u = starter("quest", EvolutionStage.ADULT, "rabbit");
        assertThatThrownBy(() -> service.claim(u, "first")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> service.claim(u, "없는것")).isInstanceOf(IllegalArgumentException.class);
        Home won = bout(u, 0);
        assertThat(won.quests()).filteredOn(q -> q.id().equals("perfect")).allMatch(q -> q.value() == 0);
        service.pick(u, won.offer().get(0).id());
        int ink0 = wallets.findByUserId(u.getId()).map(w -> w.getBalance()).orElse(0);
        Home got = service.claim(u, "first");
        assertThat(got.granted()).isEqualTo(50);
        assertThat(got.quests()).filteredOn(q -> q.id().equals("first")).allMatch(q -> q.claimed());
        assertThat(wallets.findByUserId(u.getId()).orElseThrow().getBalance()).isEqualTo(ink0 + 50);
        assertThatThrownBy(() -> service.claim(u, "first")).isInstanceOf(IllegalStateException.class);
        assertThat(wallets.findByUserId(u.getId()).orElseThrow().getBalance()).isEqualTo(ink0 + 50);
    }

    @Test
    @DisplayName("지켜 낼수록 세져서 완성작의 한 판은 언젠가 끝난다(잡혀가거나, 사장을 이기고 쓰러지거나). 카드는 여덟 장까지만 가진다")
    void eventuallyCaptured() {
        User u = starter("long", EvolutionStage.ADULT, "tiger");
        Home h = service.home(u);
        for (int i = 0; i < 60 && !h.phase().equals("captured") && !h.phase().equals("fallen"); i++) {
            h = bout(u, MASH);
            if (h.phase().equals("pick")) h = service.pick(u, h.offer().get(0).id());
            assertThat(h.cards().size()).isLessThanOrEqualTo(rules.maxCards());
        }
        assertThat(h.phase()).isIn("captured", "fallen");
        assertThat(h.wins()).isGreaterThan(3);
        assertThat(h.gained()).isEqualTo(rules.stars(h.wins(), 2, java.util.Map.of()));
    }

    @Test
    @DisplayName("돌봄이 숫자가 된다: 소화한 양이 기본 숫자에 더해지고, 아프면 0.7배 · 알약으로 파워를 올리면 낫는 중(여전히 0.7배) · 판의 숫자는 맞설 때 굳는다")
    void careCounts() {
        User u = starter("care", EvolutionStage.BABY, "rabbit");
        Home h = service.devCondition(u, 100, 60);
        assertThat(h.power()).isEqualTo(new InvasionViews.PowerView(30, 6, 36, 36, "none", 0));

        Home ill = service.devCondition(u, null, 10);
        assertThat(ill.power()).isEqualTo(new InvasionViews.PowerView(30, 6, 36, 25, "sick", 0));
        Home mend = service.devCondition(u, null, 45);
        assertThat(mend.power()).isEqualTo(new InvasionViews.PowerView(30, 6, 36, 25, "mend", 3600));
        clock.plusSeconds(600);
        assertThat(service.home(u).power().mendLeftSeconds()).isEqualTo(3000);

        clock.plusSeconds(7200);
        assertThat(service.home(u).power().sick()).isEqualTo("none");
        service.devCondition(u, null, 10);
        Fight f = service.fight(u);
        assertThat(f.base()).containsExactly(25, 26);
        assertThat(f.sick()).isTrue();
        assertThat(f.fullBase()).isEqualTo(36);
        service.devCondition(u, 500, 100);
        assertThat(service.fight(u).base()).containsExactly(25, 26);
        clock.plusSeconds(9);
        assertThat(service.finish(u, 0).phase()).isEqualTo("captured");
    }

    @Test
    @DisplayName("하루 한 번: 침공은 저녁 8시에 온다. 지켜 내면 다음은 내일 8시. 8시가 코앞일 때 시작한 끄적이는 내일부터")
    void dailyAtEight() {
        service.useInterval(0);
        clock.setKst("2026-12-06T10:00:00");
        User u = starter("daily", EvolutionStage.ADULT, "rabbit");
        Home h = service.home(u);
        assertThat(h.nextAt()).isEqualTo(ms(LocalDateTime.of(2026, 12, 6, 20, 0)));
        assertThat(h.bonusAt()).isZero();
        clock.setKst("2026-12-06T19:45:00");
        assertThat(service.home(u).canPostpone()).isTrue();
        assertThat(service.home(starter("late", EvolutionStage.ADULT, "rabbit")).nextAt()).isEqualTo(ms(LocalDateTime.of(2026, 12, 7, 20, 0)));
        clock.setKst("2026-12-06T20:05:00");
        service.fight(u);
        clock.plusSeconds(9);
        Home next = service.pick(u, service.finish(u, MASH).offer().get(0).id());
        assertThat(next.nextAt()).isEqualTo(ms(LocalDateTime.of(2026, 12, 7, 20, 0)));
        assertThat(next.wins()).isEqualTo(1);
        clock.setKst("2026-12-09T09:00:00");
        assertThat(service.home(u).nextAt()).isEqualTo(ms(LocalDateTime.of(2026, 12, 7, 20, 0)));
        service.fight(u);
        clock.plusSeconds(9);
        Home later = service.pick(u, service.finish(u, MASH).offer().get(0).id());
        assertThat(later.nextAt()).isEqualTo(ms(LocalDateTime.of(2026, 12, 9, 20, 0)));
        assertThat(later.wins()).isEqualTo(2);
    }

    @Test
    @DisplayName("덤 침공: 와 있을 때만 맞설 수 있다. 져도 잡혀가지 않고 아무것도 바뀌지 않는다. 보내면 사라진다")
    void bonusLoseOrSkip() {
        User u = starter("bonusL", EvolutionStage.BABY, "rabbit");
        Home h = service.home(u);
        assertThat(h.bonusAt()).isZero();
        assertThatThrownBy(() -> service.fight(u, true)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "INVASION_NOT_DUE");
        Home due = service.rush(u, true);
        assertThat(due.bonusAt()).isEqualTo(ms(now()));
        assertThat(due.nextAt()).isEqualTo(h.nextAt());
        service.devCondition(u, null, 10);
        Fight f = service.fight(u, true);
        assertThat(f.bonus()).isTrue();
        assertThat(f.base()).containsExactly(21, 26);
        assertThat(service.home(u).bonusAt()).isZero();
        clock.plusSeconds(9);
        Home lost = service.finish(u, 0);
        assertThat(lost.result()).isEqualTo(new InvasionViews.ResultView("bonus", false, 0, false));
        assertThat(lost).extracting(Home::phase, Home::wins, Home::stars, Home::gained, Home::bonusAt, Home::nextAt).containsExactly("wait", 0, 0, 0, 0L, h.nextAt());
        assertThat(lost.quests()).allMatch(q -> q.value() == 0 || q.id().equals("cards5"));
        assertThatThrownBy(() -> service.fight(u, true)).isInstanceOf(CodedException.class);

        User v = starter("bonusS", EvolutionStage.BABY, "rabbit");
        service.home(v);
        assertThat(service.rush(v, true).bonusAt()).isPositive();
        assertThat(service.skipBonus(v).bonusAt()).isZero();
        assertThatThrownBy(() -> service.fight(v, true)).isInstanceOf(CodedException.class);
    }

    @Test
    @DisplayName("덤 침공을 이기면 검은 잉크를 받고, 때때로 높은 등급 응원카드를 고른다. 골라도 지켜 낸 횟수 · 다음 침공은 그대로다")
    void bonusWin() {
        boolean sawCard = false, sawPlain = false;
        for (int i = 0; i < 80 && !(sawCard && sawPlain); i++) {
            User u = starter("bonusW" + i, EvolutionStage.ADULT, "rabbit");
            Home h = service.home(u);
            int ink0 = wallets.findByUserId(u.getId()).map(w -> w.getBalance()).orElse(0);
            service.rush(u, true);
            service.fight(u, true);
            clock.plusSeconds(9);
            Home won = service.finish(u, MASH);
            assertThat(won.result().kind()).isEqualTo("bonus");
            assertThat(won.result().won()).isTrue();
            assertThat(won.result().ink()).isEqualTo(20);
            assertThat(won.granted()).isEqualTo(20);
            assertThat(wallets.findByUserId(u.getId()).orElseThrow().getBalance()).isEqualTo(ink0 + 20);
            assertThat(won.wins()).isZero();
            assertThat(won.nextAt()).isEqualTo(h.nextAt());
            if (!won.result().card()) {
                sawPlain = true;
                assertThat(won).extracting(Home::phase, Home::offerBonus).containsExactly("wait", false);
                continue;
            }
            sawCard = true;
            assertThat(won).extracting(Home::phase, Home::offerBonus).containsExactly("pick", true);
            assertThat(won.offer()).isNotEmpty().allMatch(c -> c.grade().equals("r") || c.grade().equals("sr"));
            Home got = service.pick(u, won.offer().get(0).id());
            assertThat(got).extracting(Home::phase, Home::wins, Home::offerBonus, Home::nextAt).containsExactly("wait", 0, false, h.nextAt());
            assertThat(ids(got.cards())).containsExactly("blade", "hold", won.offer().get(0).id());
            assertThat(got.quests()).filteredOn(q -> q.id().equals("first")).allMatch(q -> q.value() == 0);
        }
        assertThat(sawCard).as("카드가 열린 적이 있다").isTrue();
        assertThat(sawPlain).as("잉크만 받은 적이 있다").isTrue();
    }

    @Test
    @DisplayName("침공 알람: 침공이 30분 안에 오는 사람에게만, 그 침공의 시각을 표로 삼아 알림을 맡긴다. 맞서는 중 · 카드 고르는 중 · 끄적이가 바뀐 사람은 뺀다")
    void soonPush() {
        com.tamagochi.tamagochi.service.push.PushService push = mock(com.tamagochi.tamagochi.service.push.PushService.class);
        when(push.sendEvent(any(), anyString(), anyString(), org.mockito.ArgumentMatchers.anyInt(), any())).thenReturn(true);
        InvasionPushScheduler scheduler = new InvasionPushScheduler(states, pets, push, rules, clock);
        User soon = starter("soon", EvolutionStage.ADULT, "rabbit"), far = starter("far", EvolutionStage.ADULT, "rabbit"), gone = starter("gone", EvolutionStage.ADULT, "rabbit");
        Home h = service.home(soon);
        service.home(gone);
        clock.plusSeconds(7200 - 1500);
        service.home(far);
        tamagotchiService.reset(gone);
        int before = org.mockito.Mockito.mockingDetails(push).getInvocations().size();
        scheduler.tick(now());
        org.mockito.ArgumentCaptor<Tamagotchi> who = org.mockito.ArgumentCaptor.forClass(Tamagotchi.class);
        org.mockito.Mockito.verify(push, org.mockito.Mockito.atLeastOnce()).sendEvent(who.capture(), org.mockito.ArgumentMatchers.eq("invasion"), anyString(), org.mockito.ArgumentMatchers.eq(2), any());
        List<Long> users = who.getAllValues().stream().map(p -> p.getUser().getId()).toList();
        assertThat(users).contains(soon.getId()).doesNotContain(far.getId(), gone.getId());
        org.mockito.Mockito.verify(push).sendEvent(org.mockito.ArgumentMatchers.argThat(p -> p.getUser().getId().equals(soon.getId())), org.mockito.ArgumentMatchers.eq("invasion"),
                org.mockito.ArgumentMatchers.eq(java.time.Instant.ofEpochMilli(h.nextAt()).atZone(EconomyTestClock.SEOUL).toLocalDateTime().toString()), org.mockito.ArgumentMatchers.eq(2), any());
        assertThat(before).isZero();
        clock.plusSeconds(1500);
        service.fight(soon);
        org.mockito.Mockito.clearInvocations(push);
        scheduler.tick(now());
        org.mockito.Mockito.verify(push, org.mockito.Mockito.never()).sendEvent(org.mockito.ArgumentMatchers.argThat(p -> p.getUser().getId().equals(soon.getId())), anyString(), anyString(), org.mockito.ArgumentMatchers.anyInt(), any());
    }

    @Test
    @DisplayName("세 합으로 나눈 판: 맞서기가 합을 주고, 합마다 두드린 수로 끝낸다. 다른 합에서 두드린 것은 넘어가지 않고, 사람이 낼 수 없는 연타는 깎인다")
    void threeActs() {
        User a = starter("actsa", EvolutionStage.BABY, "rabbit");
        clock.now = java.time.Instant.ofEpochMilli(service.home(a).nextAt());
        Fight f = service.fight(a);
        assertThat(f.acts()).extracting(InvasionRules.Act::name).containsExactly("1합", "결판");
        assertThat(f.acts().get(0).mine()).containsExactly(0);
        assertThat(f.acts().get(1).mine()).containsExactly(1);
        clock.plusSeconds(20);
        assertThat(service.finish(a, 0, null, List.of(99, 0)).phase()).isEqualTo("pick");

        User b = starter("actsb", EvolutionStage.BABY, "rabbit");
        weak(b);
        clock.now = java.time.Instant.ofEpochMilli(service.home(b).nextAt());
        service.fight(b);
        clock.plusSeconds(20);
        assertThat(service.finish(b, 0, null, List.of(0, 0)).phase()).isEqualTo("captured");

        User c = starter("actsc", EvolutionStage.BABY, "rabbit");
        weak(c);
        clock.now = java.time.Instant.ofEpochMilli(service.home(c).nextAt());
        service.fight(c);
        assertThat(service.finish(c, 99, null, List.of(99, 99)).phase()).isEqualTo("captured");

        User d = starter("actsd", EvolutionStage.BABY, "rabbit");
        clock.now = java.time.Instant.ofEpochMilli(service.home(d).nextAt());
        service.fight(d);
        clock.plusSeconds(9);
        assertThat(service.finish(d, MASH).phase()).isEqualTo("pick");
    }

    @Test
    @DisplayName("API: 홈 · 지금 침공(개발) · 맞서기 · 끝내기 · 고르기가 앱이 쓰는 모양으로 오고, 남의 것은 못 부른다")
    void api() throws Exception {
        User u = starter("api", EvolutionStage.CHILD, "tiger");
        String id = u.getTossUserId(), bearer = "Bearer " + tokens.issue(id), me = "{\"tossUserId\":\"" + id + "\"";
        mvc.perform(get("/api/invasion/" + id).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.starter").value("tiger"))
                .andExpect(jsonPath("$.stage").value(1))
                .andExpect(jsonPath("$.phase").value("wait"))
                .andExpect(jsonPath("$.cards[0].id").value("blade"))
                .andExpect(jsonPath("$.cards[0].plus").value(7))
                .andExpect(jsonPath("$.cards[0].kind").value("fast"))
                .andExpect(jsonPath("$.cards[1].kind").value("turn"))
                .andExpect(jsonPath("$.cards[1].behind").value(22))
                .andExpect(jsonPath("$.cards[1].weight").value(2))
                .andExpect(jsonPath("$.cards[0].grade").value("c"))
                .andExpect(jsonPath("$.nextAt").isNumber())
                .andExpect(jsonPath("$.quests.length()").value(8))
                .andExpect(jsonPath("$.passives").isMap())
                .andExpect(jsonPath("$.fighting").value(false))
                .andExpect(jsonPath("$.bonusAt").value(0))
                .andExpect(jsonPath("$.offerBonus").value(false))
                .andExpect(jsonPath("$.passiveRule.costs.tough.length()").value(5))
                .andExpect(jsonPath("$.passiveRule.costs.weak[0]").value(4))
                .andExpect(jsonPath("$.passiveRule.toughMs").value(400))
                .andExpect(jsonPath("$.passiveRule.firstCount").value(2))
                .andExpect(jsonPath("$.power.stageBase").value(55))
                .andExpect(jsonPath("$.power.digestPlus").value(0))
                .andExpect(jsonPath("$.power.base").value(55))
                .andExpect(jsonPath("$.power.sick").value("none"));
        mvc.perform(post("/api/invasion/dev-condition").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(me + ",\"digested\":50,\"strength\":10}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.power.full").value(58))
                .andExpect(jsonPath("$.power.base").value(41))
                .andExpect(jsonPath("$.power.sick").value("sick"));
        mvc.perform(post("/api/invasion/dev-condition").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(me + ",\"digested\":0,\"strength\":100}"))
                .andExpect(status().isOk());
        clock.plusSeconds(3700);
        mvc.perform(post("/api/invasion/fight").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(me + "}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVASION_NOT_DUE"));
        mvc.perform(post("/api/invasion/rush").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(me + "}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/invasion/fight").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(me + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.foeTag").value("카트리지 수거부 인턴"))
                .andExpect(jsonPath("$.foe.deptId").value("pickup"))
                .andExpect(jsonPath("$.base[0]").value(55))
                .andExpect(jsonPath("$.base[1]").value(26))
                .andExpect(jsonPath("$.cards.length()").value(2))
                .andExpect(jsonPath("$.foeCards[0].at").isNumber())
                .andExpect(jsonPath("$.windowMs").value(6000))
                .andExpect(jsonPath("$.fullTaps").value(18))
                .andExpect(jsonPath("$.acts[0].name").value("1합"))
                .andExpect(jsonPath("$.acts[0].mine[0]").value(0))
                .andExpect(jsonPath("$.acts[1].name").value("결판"))
                .andExpect(jsonPath("$.skills[0].name").value("망토 돌진"))
                .andExpect(jsonPath("$.skills[1].template").value("shockwave"));
        clock.plusSeconds(9);
        mvc.perform(post("/api/invasion/finish").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(me + ",\"taps\":40,\"burstAt\":[900,3000]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phase").value("pick"))
                .andExpect(jsonPath("$.offer.length()").value(3));
        String card = service.home(u).offer().get(0).id();
        mvc.perform(post("/api/invasion/pick").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(me + ",\"card\":\"" + card + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phase").value("wait"))
                .andExpect(jsonPath("$.wins").value(1))
                .andExpect(jsonPath("$.cards.length()").value(3));
        mvc.perform(post("/api/invasion/rush").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(me + ",\"bonus\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.bonusAt").isNumber());
        mvc.perform(post("/api/invasion/fight").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(me + ",\"bonus\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.bonus").value(true));
        clock.plusSeconds(9);
        mvc.perform(post("/api/invasion/finish").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(me + ",\"taps\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.kind").value("bonus"))
                .andExpect(jsonPath("$.result.won").isBoolean())
                .andExpect(jsonPath("$.wins").value(1));
        mvc.perform(post("/api/invasion/bonus-skip").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(me + "}"))
                .andExpect(status().isOk());
        User other = starter("api2", EvolutionStage.CHILD, "rabbit");
        mvc.perform(get("/api/invasion/" + other.getTossUserId()).header("Authorization", bearer)).andExpect(status().is4xxClientError());
    }

    private static final String RUN = "{\"night\":0,\"hp\":31,\"sp\":7,\"skills\":[]}";

    private Home skillBout(User u, boolean won, String run) {
        Home h = service.home(u);
        if (ms(now()) < h.nextAt()) clock.now = java.time.Instant.ofEpochMilli(h.nextAt());
        service.fight(u, false, true);
        clock.plusSeconds(200);
        return service.night(u, won, run);
    }

    @Test
    @DisplayName("기술 싸움: 이기면 보상을 고를 차례(판이 적힌다) → 보상이 든 판을 알리면 지켜 낸 횟수가 오르고 다시 기다린다. 지면 잡혀가고, 다시 시작하면 판이 비워진다")
    void skillBattle() {
        User u = starter("skill", EvolutionStage.BABY, "rabbit");
        assertThat(service.home(u).skillRun()).isNull();
        assertThat(service.home(u).winInk()).isEqualTo(rules.winInk(0));
        int before = wallets.findByUserId(u.getId()).orElseThrow().getBalance();
        Home won = skillBout(u, true, RUN);
        assertThat(won).extracting(Home::phase, Home::wins, Home::fighting).containsExactly("pick", 0, false);
        assertThat(won.result().ink()).isEqualTo(rules.winInk(0)).isGreaterThan(0);
        assertThat(wallets.findByUserId(u.getId()).orElseThrow().getBalance()).isEqualTo(before + rules.winInk(0));
        assertThat(won.result()).extracting(InvasionViews.ResultView::kind, InvasionViews.ResultView::won).containsExactly("daily", true);
        assertThat(won.skillRun()).contains("\"hp\":31");
        assertThat(service.night(u, false, RUN).phase()).isEqualTo("pick");
        Home next = service.reward(u, RUN.replace("\"hp\":31", "\"hp\":40"));
        assertThat(next).extracting(Home::phase, Home::wins).containsExactly("wait", 1);
        assertThat(next.skillRun()).contains("\"hp\":40");
        assertThat(next.nextAt()).isGreaterThan(ms(now()));
        assertThat(service.reward(u, RUN).wins()).isEqualTo(1);
        assertThat(service.home(u).skillRun()).contains("\"hp\":40");
        assertThat(service.saveRun(u, RUN.replace("\"sp\":7", "\"sp\":12")).skillRun()).contains("\"sp\":12");
        Home lost = skillBout(u, false, RUN);
        assertThat(lost.phase()).isEqualTo("captured");
        assertThat(lost.result().ink()).isZero();
        assertThat(lost.gained()).isGreaterThan(0);
        assertThat(service.saveRun(u, RUN).phase()).isEqualTo("captured");
        Home again = service.restart(u, "rabbit");
        assertThat(again.skillRun()).isNull();
        pets.findActiveByUserId(u.getId()).ifPresent(p -> { tamagotchiService.forceEvolve(u); });
        assertThat(service.home(u).winInk()).isZero();
        int kept = wallets.findByUserId(u.getId()).orElseThrow().getBalance();
        Home rewon = skillBout(u, true, RUN);
        assertThat(rewon.result().ink()).isZero();
        assertThat(wallets.findByUserId(u.getId()).orElseThrow().getBalance()).isEqualTo(kept);
        service.reward(u, RUN);
        assertThat(service.home(u).winInk()).isEqualTo(rules.winInk(1));
        assertThat(skillBout(u, true, RUN).result().ink()).isEqualTo(rules.winInk(1));
    }

    @Test
    @DisplayName("먼저 맞서기: 침공 시각 전에도 기술 싸움으로 다음 악당을 부른다. 지켜 내면 직급이 오르고 그날의 침공 시각은 다시 잡힌다. 이어서 또 부를 수 있고, 지면 잡혀간다. 연타 응원 · 덤 침공으로는 못 부른다")
    void fightEarly() {
        User u = starter("early", EvolutionStage.BABY, "rabbit");
        Home h = service.home(u);
        assertThat(h.nextAt()).isGreaterThan(ms(now()));
        assertThatThrownBy(() -> service.fight(u, false, true)).isInstanceOf(CodedException.class);
        assertThatThrownBy(() -> service.fight(u, false, false, true)).isInstanceOf(CodedException.class);
        assertThatThrownBy(() -> service.fight(u, true, true, true)).isInstanceOf(CodedException.class);
        service.fight(u, false, true, true);
        assertThat(service.home(u).fighting()).isTrue();
        assertThat(service.night(u, true, RUN).phase()).isEqualTo("pick");
        Home next = service.reward(u, RUN);
        assertThat(next).extracting(Home::phase, Home::wins).containsExactly("wait", 1);
        assertThat(next.nextAt()).isGreaterThan(ms(now()));
        service.fight(u, false, true, true);
        assertThat(service.night(u, false, RUN).phase()).isEqualTo("captured");
    }

    @Test
    @DisplayName("기술 싸움을 두고 나갔다: 30분 안에는 같은 판이 이어지고, 넘기면 진 것으로 결판난다(알림 left_lost). 판이 아닌 글 · 너무 큰 판은 거절하고 판을 끝내지 않는다")
    void skillBattleLeft() {
        User u = starter("skleft", EvolutionStage.BABY, "rabbit");
        clock.now = java.time.Instant.ofEpochMilli(service.home(u).nextAt());
        Fight f = service.fight(u, false, true);
        clock.plusSeconds(rules.manualGraceSeconds() - 60);
        assertThat(service.home(u).fighting()).isTrue();
        assertThat(service.fight(u, false, true)).isEqualTo(f);
        assertThatThrownBy(() -> service.night(u, true, "[1,2]")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.night(u, true, "x".repeat(InvasionService.MAX_RUN + 1))).isInstanceOf(IllegalArgumentException.class);
        assertThat(service.home(u).fighting()).isTrue();
        clock.plusSeconds(61);
        assertThat(service.home(u)).extracting(Home::phase, Home::notice).containsExactly("captured", "left_lost");
    }

    @Test
    @DisplayName("기술 싸움 · 덤 침공: 이기면 잉크를 받고 판이 적힌다. 져도 잡혀가지 않는다. 지켜 낸 횟수는 그대로다")
    void skillBattleBonus() {
        User u = starter("skbonus", EvolutionStage.BABY, "rabbit");
        service.home(u);
        service.rush(u, true);
        service.fight(u, true, true);
        Home won = service.night(u, true, RUN);
        assertThat(won).extracting(Home::phase, Home::wins).containsExactly("wait", 0);
        assertThat(won.result()).extracting(InvasionViews.ResultView::kind, InvasionViews.ResultView::won, InvasionViews.ResultView::ink).containsExactly("bonus", true, rules.bonusInk());
        assertThat(won.skillRun()).contains("\"hp\":31");
        clock.plusSeconds(86400);
        service.home(u);
        service.rush(u, true);
        service.fight(u, true, true);
        Home lost = service.night(u, false, RUN);
        assertThat(lost).extracting(Home::phase, Home::wins).containsExactly("wait", 0);
        assertThat(lost.result()).extracting(InvasionViews.ResultView::won, InvasionViews.ResultView::ink).containsExactly(false, 0);
        for (int i = 0; i < 2; i++) {
            service.rush(u, true);
            service.fight(u, true, true);
            Home again = service.night(u, true, RUN);
            assertThat(again).extracting(Home::phase, Home::fighting).containsExactly("wait", false);
            assertThat(again.result().ink()).isEqualTo(rules.bonusInk());
        }
    }

    @Test
    @DisplayName("기술 싸움 · 사장: 부서마다 인턴부터 이사까지 다 지켜 낸 스타팅이 사장을 이기면 쓰러지고 알이 남는다")
    void skillBattleBoss() {
        User u = starter("skboss", EvolutionStage.ADULT, "rabbit");
        for (int i = 0; i < rules.bossAt(); i++) {
            assertThat(skillBout(u, true, RUN).phase()).isEqualTo("pick");
            service.reward(u, RUN);
        }
        assertThat(service.home(u)).extracting(Home::rank, Home::wins).containsExactly("사장", rules.bossAt());
        Home end = skillBout(u, true, RUN);
        assertThat(end.phase()).isEqualTo("fallen");
        assertThat(end.result().kind()).isEqualTo("boss");
        assertThat(end.result().ink()).isEqualTo(rules.winInk(rules.bossAt()));
        assertThat(rules.winInk(3)).isGreaterThan(rules.winInk(0));
        assertThat(end.bossBeaten()).isTrue();
    }

    @Test
    @DisplayName("API · 기술 싸움: 맞서기(manual) → night → reward → run 이 앱이 쓰는 모양으로 오간다")
    void skillBattleApi() throws Exception {
        User u = starter("skapi", EvolutionStage.CHILD, "tiger");
        String id = u.getTossUserId(), bearer = "Bearer " + tokens.issue(id), me = "{\"tossUserId\":\"" + id + "\"";
        String run = ",\"run\":\"{\\\"night\\\":0,\\\"hp\\\":31}\"";
        service.home(u);
        service.rush(u);
        mvc.perform(post("/api/invasion/fight").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(me + ",\"manual\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.foe.deptId").value("pickup"));
        mvc.perform(post("/api/invasion/night").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(me + ",\"won\":true" + run + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phase").value("pick"))
                .andExpect(jsonPath("$.result.won").value(true))
                .andExpect(jsonPath("$.skillRun").value("{\"night\":0,\"hp\":31}"));
        mvc.perform(post("/api/invasion/reward").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(me + run + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phase").value("wait"))
                .andExpect(jsonPath("$.wins").value(1));
        mvc.perform(post("/api/invasion/run").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(me + ",\"run\":\"{\\\"hp\\\":50}\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skillRun").value("{\"hp\":50}"));
    }

    private int ink(User u) {
        return wallets.findByUserId(u.getId()).orElseThrow().getBalance();
    }

    private void setInk(User u, int amount) {
        var wallet = wallets.findByUserId(u.getId()).orElseThrow();
        wallet.use(wallet.getBalance());
        wallet.charge(amount);
        wallets.save(wallet);
    }

    private Home cornerBout(User u, boolean won) {
        Home h = service.home(u);
        if (ms(now()) < h.nextAt()) clock.now = java.time.Instant.ofEpochMilli(h.nextAt());
        service.fight(u, false, true);
        clock.plusSeconds(200);
        return service.night(u, won, RUN, true);
    }

    private void refuseCornerItem(User u, String requestId, String code) {
        int before = ink(u);
        assertThatThrownBy(() -> service.buyCornerItem(u, requestId)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", code);
        assertThat(ink(u)).isEqualTo(before);
    }

    @Test
    @DisplayName("몰림: corner 없이 지면 예전처럼 바로 잡혀가고 잉크는 그대로다")
    void cornerOffIsOld() {
        User u = starter("cnoff", EvolutionStage.BABY, "rabbit");
        setInk(u, 1000);
        Home lost = skillBout(u, false, RUN);
        assertThat(lost).extracting(Home::phase, Home::cornered, Home::stolen).containsExactly("captured", false, null);
        assertThat(ink(u)).isEqualTo(1000);
    }

    @Test
    @DisplayName("몰림: 처음 지면 잉크의 30%(내림)를 빼앗기고 몰린다. 잡혀가지 않고 승수 · 판은 남고 다음 침공이 잡힌다. 몰린 채 또 지면 잡혀가고 몰림이 풀린다")
    void cornerThenCaptured() {
        User u = starter("cn", EvolutionStage.BABY, "rabbit");
        cornerBout(u, true);
        service.reward(u, RUN);
        setInk(u, 1005);
        Home lost = cornerBout(u, false);
        assertThat(lost).extracting(Home::phase, Home::fighting, Home::cornered, Home::stolen, Home::wins, Home::gained)
                .containsExactly("wait", false, true, 301, 1, 0);
        assertThat(lost.result()).extracting(InvasionViews.ResultView::kind, InvasionViews.ResultView::won, InvasionViews.ResultView::ink).containsExactly("daily", false, 0);
        assertThat(lost).extracting(Home::cornerItemsBought, Home::cornerItemMax, Home::cornerItemPrice).containsExactly(0, 3, 300);
        assertThat(lost.skillRun()).contains("\"hp\":31");
        assertThat(lost.nextAt()).isEqualTo(ms(now().plusHours(2)));
        assertThat(ink(u)).isEqualTo(704);
        assertThat(states.findByUserId(u.getId()).orElseThrow().getBestStreak()).isEqualTo(1);
        assertThat(service.night(u, false, RUN, true)).extracting(Home::phase, Home::cornered, Home::stolen).containsExactly("wait", true, null);
        assertThat(service.home(u)).extracting(Home::cornered, Home::stolen).containsExactly(true, null);

        Home gone = cornerBout(u, false);
        assertThat(gone).extracting(Home::phase, Home::cornered, Home::stolen, Home::cornerItemsBought).containsExactly("captured", false, null, 0);
        assertThat(gone.gained()).isPositive();
        assertThat(ink(u)).isEqualTo(704);
    }

    @Test
    @DisplayName("몰림: 이기면 풀리고, 그 뒤에 지면 다시 처음 지는 것이다")
    void cornerClearedByWin() {
        User u = starter("cnwin", EvolutionStage.BABY, "rabbit");
        setInk(u, 1000);
        cornerBout(u, false);
        service.buyCornerItem(u, "a");
        assertThat(cornerBout(u, true)).extracting(Home::phase, Home::cornered, Home::cornerItemsBought).containsExactly("pick", false, 0);
        service.reward(u, RUN);
        setInk(u, 100);
        assertThat(cornerBout(u, false)).extracting(Home::phase, Home::cornered, Home::stolen, Home::cornerItemsBought).containsExactly("wait", true, 30, 0);
    }

    @Test
    @DisplayName("몰림: 잉크가 없으면 차감 없이 몰린다. 끄적이가 바뀌면 몰림이 풀린다")
    void cornerWithoutInk() {
        User u = starter("cnzero", EvolutionStage.BABY, "rabbit");
        setInk(u, 0);
        assertThat(cornerBout(u, false)).extracting(Home::phase, Home::cornered, Home::stolen).containsExactly("wait", true, 0);
        assertThat(ink(u)).isZero();
        tamagotchiService.reset(u);
        Tamagotchi egg = pets.findActiveByUserId(u.getId()).orElseThrow();
        egg.adoptStarter("tiger");
        pets.save(egg);
        tamagotchiService.forceEvolve(u);
        assertThat(service.home(u)).extracting(Home::starter, Home::cornered).containsExactly("tiger", false);
    }

    @Test
    @DisplayName("몰림: 먼저 맞서기로 져도 같은 규칙이다")
    void cornerEarly() {
        User u = starter("cnearly", EvolutionStage.BABY, "rabbit");
        service.home(u);
        setInk(u, 1000);
        service.fight(u, false, true, true);
        assertThat(service.night(u, false, RUN, true)).extracting(Home::phase, Home::cornered, Home::stolen).containsExactly("wait", true, 300);
        service.fight(u, false, true, true);
        assertThat(service.night(u, false, RUN, true)).extracting(Home::phase, Home::cornered, Home::stolen).containsExactly("captured", false, null);
        assertThat(ink(u)).isEqualTo(700);
    }

    @Test
    @DisplayName("몰림: 덤 침공에서 진 것은 몰림으로 이어지지 않고, 사장에게 진 것은 여느 침공처럼 몰린다")
    void cornerBonusAndBoss() {
        User u = starter("cnbonus", EvolutionStage.BABY, "rabbit");
        service.home(u);
        setInk(u, 1000);
        service.rush(u, true);
        service.fight(u, true, true);
        assertThat(service.night(u, false, RUN, true)).extracting(Home::phase, Home::cornered, Home::stolen).containsExactly("wait", false, null);
        assertThat(ink(u)).isEqualTo(1000);

        User boss = starter("cnboss", EvolutionStage.ADULT, "rabbit");
        toBoss(boss, false);
        assertThat(cornerBout(boss, false)).extracting(Home::phase, Home::cornered, Home::rank).containsExactly("wait", true, "사장");
        assertThat(cornerBout(boss, false).phase()).isEqualTo("captured");
    }

    @Test
    @DisplayName("몰림 아이템: 몰렸을 때만 잉크 300으로 세 번까지 산다. 같은 요청 번호는 한 번만 차감하고, 잉크가 모자라면 거절한다")
    void cornerItem() {
        User u = starter("cnitem", EvolutionStage.BABY, "rabbit");
        service.home(u);
        setInk(u, 1000);
        refuseCornerItem(u, "a", "INVASION_NOT_CORNERED");
        cornerBout(u, false);
        setInk(u, 1200);
        refuseCornerItem(u, " ", "BAD_REQUEST_ID");
        assertThat(service.buyCornerItem(u, "a").cornerItemsBought()).isEqualTo(1);
        assertThat(service.buyCornerItem(u, "a").cornerItemsBought()).isEqualTo(1);
        assertThat(ink(u)).isEqualTo(900);
        service.buyCornerItem(u, "b");
        setInk(u, 299);
        refuseCornerItem(u, "c", "NOT_ENOUGH_INK");
        setInk(u, 1000);
        assertThat(service.buyCornerItem(u, "c").cornerItemsBought()).isEqualTo(3);
        assertThat(service.buyCornerItem(u, "c").cornerItemsBought()).isEqualTo(3);
        assertThat(ink(u)).isEqualTo(700);
        refuseCornerItem(u, "d", "INVASION_CORNER_ITEM_MAX");
        assertThat(service.home(u).cornerItemsBought()).isEqualTo(3);
    }

    private Home leaveFight(User u, boolean corner) {
        service.home(u);
        service.fight(u, false, true, true, corner);
        clock.plusSeconds(rules.manualGraceSeconds() + 1);
        return service.home(u);
    }

    @Test
    @DisplayName("몰림 · 두고 나간 판: corner 로 연 판을 30분 넘게 두고 나가면 처음에는 몰리고, 몰린 채면 잡혀간다. 늦게 온 끝내기는 다시 빼앗지 않는다")
    void cornerLeft() {
        User u = starter("cnleft", EvolutionStage.BABY, "rabbit");
        service.home(u);
        setInk(u, 1000);
        Home left = leaveFight(u, true);
        assertThat(left).extracting(Home::phase, Home::fighting, Home::cornered, Home::notice, Home::wins).containsExactly("wait", false, true, "left_lost", 0);
        assertThat(left.nextAt()).isGreaterThan(ms(now()));
        assertThat(ink(u)).isEqualTo(700);
        assertThat(service.night(u, false, RUN, true)).extracting(Home::phase, Home::cornered, Home::stolen).containsExactly("wait", true, null);
        assertThat(ink(u)).isEqualTo(700);
        assertThat(leaveFight(u, true)).extracting(Home::phase, Home::cornered, Home::notice).containsExactly("captured", false, "left_lost");
        assertThat(ink(u)).isEqualTo(700);
    }

    @Test
    @DisplayName("몰림 · 두고 나간 판: corner 없이 연 판은 예전처럼 바로 잡혀간다. 앞 판의 corner 는 다음 판으로 넘어가지 않는다")
    void cornerLeftOff() {
        User old = starter("cnleftold", EvolutionStage.BABY, "rabbit");
        service.home(old);
        setInk(old, 1000);
        assertThat(leaveFight(old, false)).extracting(Home::phase, Home::cornered).containsExactly("captured", false);
        assertThat(ink(old)).isEqualTo(1000);

        User u = starter("cnleftnext", EvolutionStage.BABY, "rabbit");
        service.home(u);
        setInk(u, 1000);
        service.fight(u, false, true, true, true);
        service.night(u, true, RUN, true);
        service.reward(u, RUN);
        int before = ink(u);
        assertThat(leaveFight(u, false)).extracting(Home::phase, Home::cornered).containsExactly("captured", false);
        assertThat(ink(u)).isEqualTo(before);
    }

    @Test
    @DisplayName("API · 몰림: fight 가 받은 corner 가 두고 나간 판의 결판에 쓰인다")
    void cornerLeftApi() throws Exception {
        User u = starter("cnleftapi", EvolutionStage.BABY, "tiger");
        String id = u.getTossUserId(), bearer = "Bearer " + tokens.issue(id);
        service.home(u);
        mvc.perform(post("/api/invasion/fight").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                .content("{\"tossUserId\":\"" + id + "\",\"manual\":true,\"early\":true,\"corner\":true}")).andExpect(status().isOk());
        clock.plusSeconds(rules.manualGraceSeconds() + 1);
        mvc.perform(get("/api/invasion/" + id).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phase").value("wait"))
                .andExpect(jsonPath("$.cornered").value(true))
                .andExpect(jsonPath("$.notice").value("left_lost"));
    }

    @Test
    @DisplayName("API · 몰림: night(corner) 에만 stolen 이 실리고, corner-item 은 홈을 돌려준다")
    void cornerApi() throws Exception {
        User u = starter("cnapi", EvolutionStage.BABY, "tiger");
        String id = u.getTossUserId(), bearer = "Bearer " + tokens.issue(id), me = "{\"tossUserId\":\"" + id + "\"";
        service.home(u);
        setInk(u, 1000);
        service.fight(u, false, true, true);
        mvc.perform(post("/api/invasion/night").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(me + ",\"won\":false,\"corner\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phase").value("wait"))
                .andExpect(jsonPath("$.cornered").value(true))
                .andExpect(jsonPath("$.stolen").value(300));
        mvc.perform(post("/api/invasion/corner-item").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(me + ",\"requestId\":\"r1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cornerItemsBought").value(1))
                .andExpect(jsonPath("$.cornerItemMax").value(3))
                .andExpect(jsonPath("$.cornerItemPrice").value(300))
                .andExpect(jsonPath("$.stolen").doesNotExist());
        assertThat(ink(u)).isEqualTo(400);
        service.fight(u, false, true, true);
        mvc.perform(post("/api/invasion/night").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(me + ",\"won\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phase").value("captured"))
                .andExpect(jsonPath("$.cornered").value(false))
                .andExpect(jsonPath("$.stolen").doesNotExist());
    }

    private void refuseMastery(User u, String skill, Integer level, String code) {
        int before = ink(u);
        assertThatThrownBy(() -> service.master(u, skill, level)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", code);
        assertThat(ink(u)).isEqualTo(before);
    }

    private User daily(String tag) {
        service.useInterval(0);
        User u = starter(tag, EvolutionStage.BABY, "rabbit");
        service.home(u);
        setInk(u, 10_000);
        return u;
    }

    private Home early(User u, boolean won) {
        service.fight(u, false, true, true);
        clock.plusSeconds(60);
        return service.night(u, won, RUN, true);
    }

    @Test
    @DisplayName("단련: 저녁 침공을 치르면 열리고 한 단계씩 400 · 1000 · 2000 을 낸다. 이미 산 단계는 차감 없이 지금 상태만, 건너뛰면 BAD_LEVEL, 끝이면 MASTERY_MAX")
    void mastery() {
        User u = daily("ms");
        assertThat(service.home(u)).extracting(Home::masteryLock, Home::masteryCosts).containsExactly("FIGHT", List.of(400, 1000, 2000));
        assertThat(service.home(u).mastery()).hasSize(6).allSatisfy((skill, level) -> assertThat(level).isZero());
        clock.setKst("2026-12-04T20:00:00");
        assertThat(cornerBout(u, true).masteryLock()).isNull();
        setInk(u, 3500);

        refuseMastery(u, "slash", 1, "BAD_SKILL");
        refuseMastery(u, null, 1, "BAD_SKILL");
        refuseMastery(u, "burn", null, "BAD_LEVEL");
        refuseMastery(u, "burn", 0, "BAD_LEVEL");
        refuseMastery(u, "burn", 2, "BAD_LEVEL");
        assertThat(service.master(u, "burn", 1)).satisfies(m -> {
            assertThat(m.mastery()).containsEntry("burn", 1).containsEntry("heavy", 0);
            assertThat(m.masteryLock()).isNull();
            assertThat(m.ink()).isEqualTo(3100);
        });
        assertThat(service.master(u, "burn", 1).ink()).isEqualTo(3100);
        assertThat(service.master(u, "heavy", 1).ink()).isEqualTo(2700);
        assertThat(service.master(u, "burn", 2).ink()).isEqualTo(1700);
        refuseMastery(u, "burn", 3, "NOT_ENOUGH_INK");
        setInk(u, 2000);
        assertThat(service.master(u, "burn", 3)).satisfies(m -> {
            assertThat(m.mastery()).containsEntry("burn", 3);
            assertThat(m.ink()).isZero();
        });
        refuseMastery(u, "burn", 4, "MASTERY_MAX");
        assertThat(service.home(u).mastery()).containsEntry("burn", 3).containsEntry("heavy", 1).containsEntry("multi", 0);
    }

    @Test
    @DisplayName("단련: 낮에 먼저 맞서면 저녁 침공까지 치른 뒤에, 7시 30분 뒤에 먼저 맞서면 바로 열린다. 날이 바뀌면 다시 잠기고 산 단계는 그대로 돌려준다")
    void masteryAfterTheLastInvasion() {
        User noon = daily("msnoon");
        assertThat(early(noon, true).masteryLock()).isEqualTo("FIGHT");
        assertThat(service.reward(noon, RUN).masteryLock()).isEqualTo("FIGHT");
        refuseMastery(noon, "heavy", 1, "MASTERY_LOCKED_FIGHT");
        clock.setKst("2026-12-04T20:00:00");
        service.fight(noon, false, true);
        refuseMastery(noon, "heavy", 1, "MASTERY_LOCKED_FIGHT");
        clock.plusSeconds(60);
        assertThat(service.night(noon, false, RUN, true)).extracting(Home::cornered, Home::masteryLock).containsExactly(true, null);
        assertThat(service.master(noon, "heavy", 1).mastery()).containsEntry("heavy", 1);

        clock.setKst("2026-12-05T09:00:00");
        assertThat(service.home(noon).masteryLock()).isEqualTo("FIGHT");
        refuseMastery(noon, "heavy", 2, "MASTERY_LOCKED_FIGHT");
        assertThat(service.master(noon, "heavy", 1).masteryLock()).isEqualTo("FIGHT");

        clock.setKst("2026-12-04T19:31:00");
        User late = daily("mslate");
        clock.setKst("2026-12-05T19:31:00");
        assertThat(early(late, true).masteryLock()).isNull();
        assertThat(service.reward(late, RUN).masteryLock()).isNull();
        service.fight(late, false, true, true);
        refuseMastery(late, "heavy", 1, "MASTERY_LOCKED_FIGHT");
    }

    @Test
    @DisplayName("단련: 덤 침공은 치른 것으로 치지 않고, 어제 두고 나간 싸움이 오늘 결판나도 오늘 치른 것이 아니다")
    void masteryIgnoresBonusAndYesterday() {
        User bonus = daily("msbonus");
        clock.setKst("2026-12-04T20:00:00");
        service.rush(bonus, true);
        service.fight(bonus, true, true);
        clock.plusSeconds(60);
        assertThat(service.night(bonus, true, RUN, true).masteryLock()).isEqualTo("FIGHT");
        assertThat(states.findByUserId(bonus.getId()).orElseThrow().getFoughtOn()).isNull();

        clock.setKst("2026-12-04T10:00:00");
        User left = daily("msleft");
        clock.setKst("2026-12-04T23:50:00");
        service.fight(left, false, true);
        clock.setKst("2026-12-05T21:00:00");
        assertThat(service.home(left).masteryLock()).isEqualTo("FIGHT");
        assertThat(states.findByUserId(left.getId()).orElseThrow().getFoughtOn()).isEqualTo("2026-12-04");
    }

    @Test
    @DisplayName("단련: 진화 잉크를 안 낸 끄적이는 진화가 먼저다. 값이 없는 스타팅은 잠기지 않는다")
    void masteryAfterEvolution() {
        service.useInterval(0);
        for (boolean own : List.of(true, false)) {
            User u = userService.createUser("toss_inv_msevo_" + own + System.nanoTime(), "진화");
            Tamagotchi pet = Tamagotchi.builder().user(u).name("끄적이").evolutionStage(EvolutionStage.BABY).starterId(own ? null : "rabbit").ownDoodleId(own ? "msdoodle" : null)
                    .eggSince(LocalDateTime.now()).hunger(50).strength(50).build();
            org.springframework.test.util.ReflectionTestUtils.setField(pet, "level", pet.evolutionLevel());
            pets.save(pet);
            clock.setKst("2026-12-04T10:00:00");
            service.home(u);
            clock.setKst("2026-12-04T20:00:00");
            assertThat(cornerBout(u, true).masteryLock()).isEqualTo(own ? "EVOLVE" : null);
            setInk(u, 1000);
            if (own) refuseMastery(u, "bind", 1, "MASTERY_LOCKED_EVOLVE");
            else assertThat(service.master(u, "bind", 1).ink()).isEqualTo(600);
        }
    }

    @Test
    @DisplayName("단련: 잡혀가서 끄적이가 바뀌어도 단계는 남는다")
    void masteryStaysWithTheUser() {
        User u = daily("msstay");
        clock.setKst("2026-12-04T20:00:00");
        cornerBout(u, false);
        service.master(u, "drain", 1);
        clock.setKst("2026-12-05T20:00:00");
        assertThat(cornerBout(u, false).phase()).isEqualTo("captured");
        service.restart(u, "tiger");
        tamagotchiService.forceEvolve(u);
        assertThat(service.home(u)).satisfies(h -> {
            assertThat(h.starter()).isEqualTo("tiger");
            assertThat(h.mastery()).containsEntry("drain", 1);
        });
    }

    @Test
    @DisplayName("단련: 같은 요청이 겹쳐도 한 번만 빠진다")
    void masteryOnce() throws Exception {
        User u = daily("msonce");
        clock.setKst("2026-12-04T20:00:00");
        cornerBout(u, true);
        setInk(u, 5000);
        var go = new java.util.concurrent.CountDownLatch(1);
        var pool = java.util.concurrent.Executors.newFixedThreadPool(6);
        try {
            List<java.util.concurrent.Future<Integer>> all = new java.util.ArrayList<>();
            for (int i = 0; i < 6; i++) all.add(pool.submit(() -> {
                go.await();
                return service.master(u, "weaken", 1).ink();
            }));
            go.countDown();
            for (var f : all) assertThat(f.get()).isEqualTo(4600);
        } finally {
            pool.shutdownNow();
        }
        assertThat(ink(u)).isEqualTo(4600);
    }

    @Test
    @DisplayName("단련 API: 침공 응답에 단계 · 값 · 잠김이 실리고, 로그인한 본인만 산다")
    void masteryApi() throws Exception {
        User u = daily("msapi");
        clock.setKst("2026-12-04T20:00:00");
        cornerBout(u, true);
        setInk(u, 500);
        String id = u.getTossUserId(), bearer = "Bearer " + tokens.issue(id);
        String body = "{\"tossUserId\":\"" + id + "\",\"skill\":\"multi\",\"level\":1}";
        mvc.perform(get("/api/invasion/" + id).header("Authorization", bearer)).andExpect(status().isOk())
                .andExpect(jsonPath("$.mastery.multi").value(0))
                .andExpect(jsonPath("$.masteryCosts[2]").value(2000))
                .andExpect(jsonPath("$.masteryLock").value(org.hamcrest.Matchers.nullValue()));
        mvc.perform(post("/api/invasion/mastery").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/invasion/mastery").header("Authorization", "Bearer " + tokens.issue("someone")).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/invasion/mastery").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk())
                .andExpect(jsonPath("$.mastery.multi").value(1))
                .andExpect(jsonPath("$.mastery.heavy").value(0))
                .andExpect(jsonPath("$.masteryLock").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.ink").value(100));
        mvc.perform(post("/api/invasion/mastery").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(body.replace(":1}", ":2}")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NOT_ENOUGH_INK"));
    }
}
