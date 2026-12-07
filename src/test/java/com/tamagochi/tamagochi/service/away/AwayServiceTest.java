package com.tamagochi.tamagochi.service.away;

import com.tamagochi.tamagochi.domain.duel.engine.DuelRules;
import com.tamagochi.tamagochi.domain.invasion.InvasionRules;
import com.tamagochi.tamagochi.domain.invasion.InvasionState;
import com.tamagochi.tamagochi.domain.plaza.PlazaBlock;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.usage.PlazaVisit;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.away.AwayStateRepository;
import com.tamagochi.tamagochi.repository.invasion.InvasionStateRepository;
import com.tamagochi.tamagochi.repository.plaza.PlazaBlockRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.repository.usage.PlazaVisitRepository;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
import com.tamagochi.tamagochi.service.away.AwayViews.Day;
import com.tamagochi.tamagochi.service.away.AwayViews.Meet;
import com.tamagochi.tamagochi.service.economy.EconomyTestClock;
import com.tamagochi.tamagochi.service.invasion.InvasionService;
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
import java.util.Comparator;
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

/**
 * 하루 이야기 한 바퀴 (진짜 DB, 시계를 옮긴다): 첫날에는 없음 → 다음 날 세 판 · 한 줄씩 → 같은 날에는 같은 이야기 → 받기(침공의 응원카드에 한 장) → 날이 바뀌면 새 이야기.
 * 상대: 광장에 다녀간 사람의 끄적이(서로 차단한 사람은 빼고), 모자라면 스파링 상대.
 * 스프링 문맥은 InvasionServiceTest 와 같이 쓴다 (같은 설정).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AwayServiceTest {

    @MockitoBean
    @SuppressWarnings("unused")
    StringRedisTemplate redisTemplate;

    @Autowired AwayService service;
    @Autowired InvasionService invasion;
    @Autowired AwayStateRepository states;
    @Autowired InvasionStateRepository invasionStates;
    @Autowired InvasionRules rules;
    @Autowired UserService userService;
    @Autowired TamagotchiRepository pets;
    @Autowired PlazaVisitRepository visits;
    @Autowired PlazaBlockRepository blocks;
    @Autowired Clock realClock;
    @Autowired MockMvc mvc;
    @Autowired AuthTokenService tokens;

    private final EconomyTestClock clock = new EconomyTestClock();

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenReturn(true);
        service.useClock(clock);
        clock.setKst("2026-12-08T10:00:00");
    }

    @AfterEach
    void restoreClock() {
        service.useClock(realClock);
    }

    private User starter(String tag, EvolutionStage stage, String starterId, String petName) {
        User u = userService.createUser("toss_away_" + tag + "_" + System.nanoTime(), "이" + tag);
        pets.save(Tamagotchi.builder().user(u).name(petName).evolutionStage(stage).starterId(starterId).eggSince(LocalDateTime.now()).hunger(50).strength(50).build());
        return u;
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    /** 광장에 다녀간 기록을 남긴다 */
    private void visited(User u, LocalDateTime at) {
        visits.save(new PlazaVisit(u.getId(), "3d", at, at.plusMinutes(5), 0, 0));
    }

    private List<String> cardIds(User u) {
        return invasion.home(u).cards().stream().map(InvasionRules.Card::id).toList();
    }

    private static List<String> foeNames(Day d) {
        return d.meets().stream().map(m -> m.foe().name()).toList();
    }

    @Test
    @DisplayName("이야기가 없는 사람: 알 · 침공을 받지 않는 끄적이 · 끄적이 없음은 AWAY_NOT_READY (줄도 만들지 않는다)")
    void notReady() {
        User egg = starter("egg", EvolutionStage.EGG, "rabbit", "알");
        User drawn = starter("drawn", EvolutionStage.ADULT, null, "그린 아이");
        User none = userService.createUser("toss_away_none_" + System.nanoTime(), "없음");
        for (User u : List.of(egg, drawn, none)) {
            assertThatThrownBy(() -> service.story(u)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "AWAY_NOT_READY");
            assertThatThrownBy(() -> service.take(u)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "AWAY_NOT_READY");
            assertThat(states.existsByUserId(u.getId())).isFalse();
        }
    }

    @Test
    @DisplayName("첫날에는 이야기가 없고, 다음 날 세 판: 판마다 상대 · 숫자 없는 한 줄. 같은 날에는 같은 이야기, 날이 바뀌면 새 이야기")
    void firstDayThenStory() {
        User u = starter("day", EvolutionStage.ADULT, "rabbit", "분홍이");
        Day first = service.story(u);
        assertThat(first.meets()).isEmpty();
        assertThat(first.seen()).isTrue();
        assertThat(first.found()).isNull();

        clock.plusDays(1);
        Day d = service.story(u);
        assertThat(d.day()).isEqualTo("2026-12-09");
        assertThat(d.seen()).isFalse();
        assertThat(d.meets()).hasSize(AwayService.MEETS);
        assertThat(foeNames(d)).doesNotHaveDuplicates().allMatch(n -> !n.isBlank());
        for (Meet m : d.meets()) {
            assertThat(m.line()).doesNotContainPattern("\\d").endsWith(m.won() ? "!" : "…");
            assertThat(m.foe().stage()).isBetween(0, 2);
            if (m.cut() != null) {
                assertThat(m.cut().stage()).hasSize(2);
                assertThat(m.cut().stage()[0]).isBetween(0, 2);
                if (m.cut().card() != null) assertThat(m.line()).contains(m.cut().card().name());
            }
        }
        assertThat(d.meets().stream().map(Meet::line).distinct().count()).as("같은 줄이 겹치지 않는다").isGreaterThanOrEqualTo(2);
        // 같은 날: 같은 이야기 (다시 만들지 않는다)
        clock.plusSeconds(3600);
        assertThat(service.story(u)).usingRecursiveComparison().isEqualTo(d);
        // 다음 날: 안 본 채여도 새 이야기로 바뀐다
        clock.plusDays(1);
        Day next = service.story(u);
        assertThat(next.day()).isEqualTo("2026-12-10");
        assertThat(next.seen()).isFalse();
        assertThat(next.meets()).hasSize(AwayService.MEETS);
    }

    @Test
    @DisplayName("상대: 요즘 광장에 다녀간 사람의 끄적이를 만난다. 내가 차단했거나 나를 차단한 사람 · 알 · 오래전에 다녀간 사람은 만나지 않고, 모자란 자리는 스파링 상대가 채운다")
    void realOpponents() {
        User u = starter("me", EvolutionStage.CHILD, "rabbit", "분홍이");
        service.story(u);
        User a = starter("a", EvolutionStage.CHILD, "tiger", "호야");
        User b = starter("b", EvolutionStage.ADULT, "rabbit", "깡총이");
        User iBlocked = starter("x", EvolutionStage.CHILD, "tiger", "막은아이");
        User blockedMe = starter("y", EvolutionStage.CHILD, "tiger", "막힌아이");
        User egg = starter("e", EvolutionStage.EGG, "tiger", "알아이");
        User old = starter("o", EvolutionStage.CHILD, "tiger", "옛아이");
        for (User v : List.of(a, b, iBlocked, blockedMe, egg)) visited(v, now().minusHours(3));
        visited(old, now().minusDays(AwayService.RECENT_DAYS + 3));
        visited(u, now().minusHours(1));   // 나는 나를 만나지 않는다
        blocks.save(new PlazaBlock(u.getId(), iBlocked.getId()));
        blocks.save(new PlazaBlock(blockedMe.getId(), u.getId()));

        clock.plusDays(1);
        Day d = service.story(u);
        assertThat(d.meets()).hasSize(AwayService.MEETS);
        assertThat(foeNames(d)).contains("호야", "깡총이").doesNotContain("분홍이", "막은아이", "막힌아이", "알아이", "옛아이");
        Meet tiger = d.meets().stream().filter(m -> m.foe().name().equals("호야")).findFirst().orElseThrow();
        assertThat(tiger.foe().starter()).isEqualTo("tiger");
        assertThat(tiger.foe().stage()).isEqualTo(1);
        // 키운 단계가 가까운 아이가 먼저 (같은 스케치인 호야가 완성작인 깡총이보다 앞)
        assertThat(foeNames(d).indexOf("호야")).isLessThan(foeNames(d).indexOf("깡총이"));
        // 셋째 자리는 스파링 상대: 스타팅이 아니다
        Meet bot = d.meets().stream().filter(m -> !List.of("호야", "깡총이").contains(m.foe().name())).findFirst().orElseThrow();
        assertThat(bot.foe().starter()).isNull();
    }

    @Test
    @DisplayName("받기: 주워 온 응원카드가 침공의 응원카드에 한 번만 들어가고, 본 이야기가 된다")
    void takeCard() {
        User u = starter("take", EvolutionStage.ADULT, "rabbit", "분홍이");
        service.story(u);
        List<String> before = cardIds(u);
        Day d = service.devNew(u, true);
        assertThat(d.seen()).isFalse();
        assertThat(d.found()).isNotNull();
        assertThat(before).doesNotContain(d.found().id());
        assertThat(d.found().name()).isNotBlank();
        assertThat(cardIds(u)).as("받기 전에는 그대로").isEqualTo(before);

        Day taken = service.take(u);
        assertThat(taken.seen()).isTrue();
        assertThat(taken.found().id()).isEqualTo(d.found().id());
        assertThat(cardIds(u)).hasSize(before.size() + 1).contains(d.found().id()).containsAll(before);
        // 두 번 받아도 한 장
        service.take(u);
        assertThat(cardIds(u)).hasSize(before.size() + 1);
        assertThat(service.story(u).seen()).isTrue();
    }

    @Test
    @DisplayName("주워 온 카드가 없는 날도 본 것으로 할 수 있다 (응원카드는 그대로)")
    void takeNothing() {
        User u = starter("none", EvolutionStage.BABY, "tiger", "호야");
        service.story(u);
        List<String> before = cardIds(u);
        Day d = service.devNew(u, false);
        assertThat(d.found()).isNull();
        assertThat(d.meets()).hasSize(AwayService.MEETS);
        assertThat(service.take(u).seen()).isTrue();
        assertThat(cardIds(u)).isEqualTo(before);
    }

    /** 가방을 그 카드들로 채운다 (처음 두 장은 버린다) */
    private void hand(User u, List<String> cards) {
        cardIds(u);   // 침공 줄을 만든다
        InvasionState s = invasionStates.findByUserId(u.getId()).orElseThrow();
        // 바라는 카드가 아닌 것은 아직 없는 바라는 카드와 바꾸고, 나머지를 채운다
        for (String c : List.copyOf(s.cardList())) {
            if (cards.contains(c)) continue;
            String add = cards.stream().filter(x -> !s.cardList().contains(x)).findFirst().orElseThrow();
            s.gift(add, c, now());
        }
        for (String c : cards) s.gift(c, null, now());
        invasionStates.save(s);
        assertThat(cardIds(u)).containsExactlyInAnyOrderElementsOf(cards);
    }

    /** 침공이 아는 카드를 세기가 작은 것부터 */
    private List<String> byPlus() {
        return DuelRules.CARDS.keySet().stream().filter(rules::knows).sorted(Comparator.comparingInt((String c) -> rules.strength(c)).thenComparing(c -> c)).toList();
    }

    @Test
    @DisplayName("가방이 꽉 찼으면: 가장 약한 카드보다 센 것만 주워 오고, 받으면 그 카드와 바뀐다 (장수는 그대로). 더 센 카드가 없으면 못 주워 온다")
    void fullHand() {
        User weak = starter("weakhand", EvolutionStage.ADULT, "rabbit", "분홍이");
        service.story(weak);
        List<String> all = byPlus();
        List<String> low = all.subList(0, rules.maxCards());
        hand(weak, low);
        String weakest = rules.weakest(cardIds(weak));
        Day d = null;
        for (int k = 0; k < 12 && (d == null || d.found() == null); k++) d = service.devNew(weak, true);
        assertThat(d.found()).as("약한 가방에는 더 센 카드가 있다").isNotNull();
        assertThat(rules.strength(d.found().id())).isGreaterThan(rules.strength(weakest));
        service.take(weak);
        assertThat(cardIds(weak)).hasSize(rules.maxCards()).contains(d.found().id()).doesNotContain(weakest);

        // 가장 센 카드로 꽉 찬 가방: 더 센 카드가 없어 아무리 굴려도 못 주워 온다
        User strong = starter("stronghand", EvolutionStage.ADULT, "rabbit", "분홍이");
        service.story(strong);
        List<String> top = all.subList(all.size() - rules.maxCards(), all.size());
        hand(strong, top);
        for (int k = 0; k < 6; k++) assertThat(service.devNew(strong, true).found()).isNull();
        assertThat(cardIds(strong)).containsExactlyInAnyOrderElementsOf(top);
    }

    @Test
    @DisplayName("주워 오는 카드는 가끔만: 이긴 판이 없으면 못 주워 오고, 여러 날을 보면 주워 온 날이 절반이 안 된다")
    void foundSometimes() {
        User u = starter("luck", EvolutionStage.ADULT, "rabbit", "분홍이");
        service.story(u);
        int found = 0, days = 40;
        for (int k = 0; k < days; k++) {
            clock.plusDays(1);
            Day d = service.story(u);
            if (d.found() == null) continue;
            found++;
            assertThat(d.meets()).anyMatch(Meet::won);
        }
        assertThat(found).isLessThan(days / 2);
    }

    @Test
    @DisplayName("끄적이가 바뀌면 그날은 이야기가 없고 다음 날부터 새 끄적이의 이야기가 생긴다")
    void newPet() {
        User u = starter("swap", EvolutionStage.ADULT, "rabbit", "분홍이");
        service.story(u);
        clock.plusDays(1);
        assertThat(service.story(u).meets()).hasSize(AwayService.MEETS);
        pets.save(Tamagotchi.builder().user(u).name("새 아이").evolutionStage(EvolutionStage.BABY).starterId("tiger").eggSince(LocalDateTime.now()).hunger(50).strength(50).build());
        Day d = service.story(u);
        assertThat(d.meets()).isEmpty();
        assertThat(d.seen()).isTrue();
        clock.plusDays(1);
        assertThat(service.story(u).meets()).hasSize(AwayService.MEETS);
    }

    @Test
    @DisplayName("API: 이야기 · 새 이야기(개발) · 받기가 앱이 쓰는 모양으로 오고, 이야기가 없는 사람은 400 AWAY_NOT_READY")
    void api() throws Exception {
        User u = starter("api", EvolutionStage.CHILD, "tiger", "호야");
        String id = u.getTossUserId(), bearer = "Bearer " + tokens.issue(id), me = "{\"tossUserId\":\"" + id + "\"";
        mvc.perform(get("/api/away/" + id).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meets").isEmpty())
                .andExpect(jsonPath("$.seen").value(true));
        mvc.perform(post("/api/away/dev-new").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(me + ",\"card\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meets.length()").value(AwayService.MEETS))
                .andExpect(jsonPath("$.meets[0].foe.name").isNotEmpty())
                .andExpect(jsonPath("$.meets[0].line").isNotEmpty())
                .andExpect(jsonPath("$.meets[0].won").isBoolean())
                .andExpect(jsonPath("$.found.id").isNotEmpty())
                .andExpect(jsonPath("$.found.name").isNotEmpty())
                .andExpect(jsonPath("$.found.grade").isNotEmpty())
                .andExpect(jsonPath("$.seen").value(false));
        mvc.perform(get("/api/away/" + id).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.seen").value(false));
        mvc.perform(post("/api/away/take").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(me + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.seen").value(true));
        User egg = starter("apiegg", EvolutionStage.EGG, "rabbit", "알");
        String eggId = egg.getTossUserId();
        mvc.perform(get("/api/away/" + eggId).header("Authorization", "Bearer " + tokens.issue(eggId)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AWAY_NOT_READY"));
    }
}
