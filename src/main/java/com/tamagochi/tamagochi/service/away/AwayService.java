package com.tamagochi.tamagochi.service.away;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamagochi.tamagochi.domain.away.AwayState;
import com.tamagochi.tamagochi.domain.away.AwayStoryTeller;
import com.tamagochi.tamagochi.domain.duel.engine.DuelBrain;
import com.tamagochi.tamagochi.domain.duel.engine.DuelFx;
import com.tamagochi.tamagochi.domain.duel.engine.DuelInkTable;
import com.tamagochi.tamagochi.domain.duel.engine.DuelJudge;
import com.tamagochi.tamagochi.domain.duel.engine.DuelMatchView;
import com.tamagochi.tamagochi.domain.duel.engine.DuelRules;
import com.tamagochi.tamagochi.domain.duel.engine.DuelistStats;
import com.tamagochi.tamagochi.domain.duel.engine.DuelistStats.GrowStats;
import com.tamagochi.tamagochi.domain.duel.engine.JudgePlayer;
import com.tamagochi.tamagochi.domain.invasion.InvasionRules;
import com.tamagochi.tamagochi.domain.invasion.InvasionState;
import com.tamagochi.tamagochi.domain.land.LandCatalog;
import com.tamagochi.tamagochi.domain.plaza.PlazaBlock;
import com.tamagochi.tamagochi.domain.spar.SparRoster;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.away.AwayStateRepository;
import com.tamagochi.tamagochi.repository.invasion.InvasionStateRepository;
import com.tamagochi.tamagochi.repository.plaza.PlazaBlockRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.PetFormRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.PetGrowDayRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.repository.usage.PlazaVisitRepository;
import com.tamagochi.tamagochi.service.away.AwayViews.Cut;
import com.tamagochi.tamagochi.service.away.AwayViews.CutCard;
import com.tamagochi.tamagochi.service.away.AwayViews.Day;
import com.tamagochi.tamagochi.service.away.AwayViews.Foe;
import com.tamagochi.tamagochi.service.away.AwayViews.Meet;
import com.tamagochi.tamagochi.service.away.AwayViews.Stored;
import com.tamagochi.tamagochi.service.duel.DuelFighters;
import com.tamagochi.tamagochi.service.duel.DuelProfileService;
import com.tamagochi.tamagochi.service.invasion.InvasionService;
import com.tamagochi.tamagochi.service.invasion.InvasionViews;
import com.tamagochi.tamagochi.service.storage.PetImageUrls;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * 하루 이야기 (2026-12-08 주인: 접히는 계책 겨루기의 계산을 살린다). 내가 없는 동안 끄적이가 광장에서 다른 끄적이들과 겨루고 온 이야기를 홈에서 한 줄씩 들려준다.
 * <pre>
 *   날이 바뀌고 처음 물어볼 때(GET /api/away) 그날의 이야기를 만든다: 세 판을 계책 겨루기의 판정 · 두뇌로 두고(DuelJudge), 판마다 한 줄(AwayStoryTeller)
 *     → 앱: 끄적이가 "광장에서 놀다 왔어!" → 시트에 한 줄씩 → (가끔) 주워 온 응원카드를 받는다(take): 침공의 응원카드에 들어간다
 * </pre>
 * - 화면에는 숫자도 규칙도 없다. 져도 잃는 것이 없다. 상대에게는 아무 일도 일어나지 않는다 (내 이야기일 뿐이다).
 * - 내 가방: 지금 가진 응원카드 가운데 몸에 맞는 앞 다섯 장. 그래서 침공에서 모은 카드가 이야기를 바꾼다.
 * - 상대: 요즘 광장에 다녀간 사람들의 끄적이(나와 키운 단계가 가까운 순서). 모자라면 스파링 상대로 채운다 (가방은 내 가방 장수만큼). 서로 차단한 사람은 만나지 않는다.
 * - 주워 오는 응원카드는 보장이 아니다 (12/8 주인: "이긴 날에도 못 주워 와도 돼"): 이긴 판마다 FOUND_PER_WIN, 하루에 한 장까지.
 *   가방이 꽉 찼으면 가장 약한 카드보다 센 것만 주워 오고, 받으면 그 카드와 바뀐다 (재 보니 오래된 카드를 밀어내면 침공을 오히려 덜 버텼다).
 * - 새 끄적이의 첫날에는 이야기가 없다 (다음 날부터). 같은 날에는 같은 이야기다.
 * - 응원카드가 침공의 것이라 침공을 받는 끄적이에게만 있다 (알 · 그림이 다 있지 않은 끄적이 · 떠난 끄적이는 AWAY_NOT_READY).
 * 한 사람의 일은 하루 이야기 줄(away_state)을 잠그고 차례로 한다. tamagotchi.invasion.enabled 와 tamagotchi.away.enabled 가 둘 다 켜져 있을 때만 만들어진다.
 * 숫자(판 수 · 확률 · 같은 단계일 확률 · 며칠 안에 다녀간 사람)는 아직 임시 값이다.
 */
@Slf4j
@Service
@ConditionalOnProperty(name = {"tamagotchi.invasion.enabled", "tamagotchi.away.enabled"}, havingValue = "true")
public class AwayService {

    /** 하루에 겨루는 판 수 */
    static final int MEETS = 3;
    /** 이긴 판마다 응원카드를 주워 올 확률 (하루에 한 장까지) */
    static final double FOUND_PER_WIN = 0.15;
    /** 스파링 상대로 채울 때: 나와 같은 단계일 확률 (아니면 한 단계 위나 아래) */
    static final double SAME_STAGE = 0.7;
    /** 이 날수 안에 광장에 다녀간 사람 가운데서 상대를 찾는다 · 한 번에 살펴보는 사람 수 */
    static final int RECENT_DAYS = 7, CANDIDATES = 12;

    private static final ObjectMapper JSON = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private static final DuelMatchView.Face FACE = new DuelMatchView.Face("끄적이", List.of(DuelMatchView.Look.EMPTY, DuelMatchView.Look.EMPTY, DuelMatchView.Look.EMPTY));

    private final AwayStateRepository states;
    private final TamagotchiRepository pets;
    private final InvasionStateRepository invasionStates;
    private final PlazaVisitRepository visits;
    private final PlazaBlockRepository blocks;
    private final InvasionService invasion;
    private final InvasionRules rules;
    /** 듀얼 프로필(계보 · 키운 방향)은 듀얼 기능이 꺼져 있어도 읽는다: 빈이 아니라 직접 만든 것을 쓴다 */
    private final DuelProfileService profiles;
    private volatile Clock clock;   // 테스트만 useClock 으로 바꾼다
    private final TransactionTemplate tx;
    private final boolean devEnabled;

    public AwayService(AwayStateRepository states, TamagotchiRepository pets, PetFormRepository forms, PetGrowDayRepository grows,
                       InvasionStateRepository invasionStates, PlazaVisitRepository visits, PlazaBlockRepository blocks,
                       InvasionService invasion, InvasionRules rules, Clock clock, PlatformTransactionManager txManager,
                       @Value("${tamagotchi.invasion.rush-enabled:false}") boolean devEnabled) {
        this.states = states;
        this.pets = pets;
        this.invasionStates = invasionStates;
        this.visits = visits;
        this.blocks = blocks;
        this.invasion = invasion;
        this.rules = rules;
        this.profiles = new DuelProfileService(pets, forms, grows);
        this.clock = clock;
        this.tx = new TransactionTemplate(txManager);
        this.devEnabled = devEnabled;
    }

    void useClock(Clock clock) {
        this.clock = clock;
    }

    // ── 하는 일 ──

    /** 내가 없는 동안 있었던 일. 날이 바뀌고 처음이면 그날의 이야기를 만든다 */
    public Day story(User user) {
        InvasionViews.Home home = ready(user);
        return locked(user, (s, pet, now) -> {
            LocalDate today = now.toLocalDate();
            if (!today.equals(s.getDay())) {
                Stored d = make(user, pet, home, today, 0, null, now);
                s.fill(today, write(d), now);
                log.info("하루 이야기 - user={}, {} · {}승 {}패{}", user.getId(), today, wins(d), d.meets().size() - wins(d), d.found() == null ? "" : " · 주워 온 카드 " + d.found());
            }
            return view(s);
        });
    }

    /** 봤다: 주워 온 응원카드가 있으면 내 응원카드에 넣는다 (한 번만) */
    public Day take(User user) {
        ready(user);
        return locked(user, (s, pet, now) -> {
            if (!s.isSeen()) {
                Stored d = read(s.getStoryJson());
                if (d != null && d.found() != null) {
                    boolean given = invasion.gift(user, d.found());
                    log.info("하루 이야기 카드 받기 - user={}, card={}{}", user.getId(), d.found(), given ? "" : " (이미 가진 카드)");
                }
                s.markSeen(now);
            }
            return view(s);
        });
    }

    /** 개발: 오늘의 이야기를 지금 새로 만든다 (tamagotchi.invasion.rush-enabled 가 켜져 있을 때만). card: true 면 카드를 주워 오게, false 면 못 주워 오게, null 이면 굴린다 */
    public Day devNew(User user, Boolean card) {
        if (!devEnabled) throw new CodedException("AWAY_DEV_OFF", "쓸 수 없는 기능이에요.");
        InvasionViews.Home home = ready(user);
        return locked(user, (s, pet, now) -> {
            s.fill(now.toLocalDate(), write(make(user, pet, home, now.toLocalDate(), System.nanoTime(), card, now)), now);
            return view(s);
        });
    }

    // ── 속 ──

    private interface Work<T> {
        T run(AwayState state, Tamagotchi pet, LocalDateTime now);
    }

    /** 침공을 받는 끄적이인지 본다 (아니면 AWAY_NOT_READY). 침공 줄이 지금 끄적이에 맞춰진다: 가진 응원카드를 여기서 읽는다 */
    private InvasionViews.Home ready(User user) {
        try {
            return invasion.home(user);
        } catch (CodedException e) {
            throw new CodedException("AWAY_NOT_READY", "아직 들려줄 이야기가 없어요.");
        }
    }

    /** 하루 이야기 줄을 잠그고 일한다. 끄적이가 바뀌었으면 새로 시작한다 (오늘은 이야기가 없다) */
    private <T> T locked(User user, Work<T> work) {
        Long userId = user.getId();
        if (!states.existsByUserId(userId)) {
            try {
                tx.executeWithoutResult(st -> states.saveAndFlush(AwayState.blank(userId, LocalDateTime.now(clock))));
            } catch (DataIntegrityViolationException e) {
                // 같은 사람의 요청이 겹쳐 다른 쪽이 먼저 만들었다: 그 줄을 쓴다
            }
        }
        return tx.execute(st -> {
            AwayState s = states.lockByUserId(userId).orElseThrow(() -> new IllegalStateException("하루 이야기 기록을 찾지 못했어요."));
            Tamagotchi pet = pets.findActiveByUserId(userId).orElseThrow(() -> new CodedException("AWAY_NOT_READY", "아직 들려줄 이야기가 없어요."));
            LocalDateTime now = LocalDateTime.now(clock);
            if (!pet.getPublicId().equals(s.getPetPublicId())) s.start(pet.getPublicId(), now.toLocalDate(), now);
            return work.run(s, pet, now);
        });
    }

    /** 그날의 이야기를 만든다: 세 판을 두고, 판마다 한 줄, 가끔 주워 온 카드. salt 가 같으면 같은 이야기 */
    private Stored make(User user, Tamagotchi pet, InvasionViews.Home home, LocalDate day, long salt, Boolean forceCard, LocalDateTime now) {
        DuelInkTable table = DuelInkTable.get();
        DuelFighters.Me me = DuelFighters.me(profiles.profile(pet), table);
        if (me == null) return new Stored(List.of(), null);
        long seed = user.getId() * 1_000_003L + day.toEpochDay() * 10_007L + salt;
        Random r = new Random(mix(seed, 5501));
        List<String> owned = home.cards().stream().map(InvasionRules.Card::id).toList();
        JudgePlayer mine = me.with(deck(owned, me.player().body()), "allin");

        List<Opponent> foes = opponents(user, me.grown(), mine.deck().size(), table, r, now);
        List<DuelJudge.Needed> judged = new ArrayList<>();
        for (int k = 0; k < foes.size(); k++) {
            judged.add(DuelJudge.judgeWithNeed("away", mine, foes.get(k).player(), FACE, FACE, (int) mix(seed, 77 + k), DuelBrain.BRAIN, DuelBrain.BRAIN));
        }
        List<AwayStoryTeller.Story> lines = AwayStoryTeller.day(judged);
        List<Meet> meets = new ArrayList<>();
        for (int k = 0; k < foes.size(); k++) {
            AwayStoryTeller.Story s = lines.get(k);
            DuelMatchView.Match m = judged.get(k).match();
            Cut cut = null;
            if (s.turn() != null) {
                DuelMatchView.Turn t = m.turns().get(s.turn());
                // 독으로 끝난 판은 까닭 계책이 장면에 서지 않는다 (맞붙은 턴이 아니다)
                CutCard card = s.card() == null || "poison".equals(s.cause()) ? null : new CutCard(s.card(), DuelRules.cardName(s.card()));
                cut = new Cut(new int[]{t.sides().get(0).stage(), t.sides().get(1).stage()}, card);
            }
            meets.add(new Meet(foes.get(k).foe(), s.won(), s.line(), cut));
        }
        int wins = (int) meets.stream().filter(Meet::won).count();
        boolean lucky = forceCard != null ? forceCard : r.nextDouble() < 1 - Math.pow(1 - FOUND_PER_WIN, wins);
        String found = null;
        if (lucky) {
            List<String> offer = new ArrayList<>(rules.offer(mix(seed, 9), home.starter(), owned, home.passives()));
            // 가방이 꽉 찼으면 가장 약한 카드보다 센 것만 주워 온다 (받으면 그 카드와 바뀐다). 그런 카드가 없으면 못 주워 온 날이다
            if (owned.size() >= rules.maxCards()) {
                int floor = rules.strength(rules.weakest(owned));
                offer.removeIf(c -> rules.strength(c) <= floor);
            }
            if (!offer.isEmpty()) found = offer.get(r.nextInt(offer.size()));
        }
        return new Stored(meets, found);
    }

    /** 겨룰 때의 가방: 가진 응원카드 가운데 판정이 아는 가방 계책이고 몸에 맞는 앞 다섯 장 */
    static List<String> deck(List<String> cards, String body) {
        List<String> deck = new ArrayList<>();
        for (String c : cards) {
            if (deck.size() >= 5) break;
            if (!DuelRules.bagCard(c) || deck.contains(c)) continue;
            String need = DuelRules.card(c).body();
            if (need == null || need.equals(body)) deck.add(c);
        }
        return deck;
    }

    record Opponent(Foe foe, JudgePlayer player) {}

    /** 만날 끄적이 셋: 요즘 광장에 다녀간 사람들의 끄적이(키운 단계가 가까운 순서), 모자라면 스파링 상대 */
    private List<Opponent> opponents(User user, int grown, int myCards, DuelInkTable table, Random r, LocalDateTime now) {
        Long me = user.getId();
        List<Long> ids = new ArrayList<>(visits.recentVisitors(me, now.minusDays(RECENT_DAYS), PageRequest.of(0, CANDIDATES)));
        Collections.shuffle(ids, r);
        Set<Long> blocked = new HashSet<>();
        for (PlazaBlock b : blocks.findByUserId(me)) blocked.add(b.getBlockedUserId());
        List<Tamagotchi> found = new ArrayList<>();
        for (Long id : ids) {
            if (blocked.contains(id)) continue;
            Tamagotchi p = pets.findActiveByUserId(id).orElse(null);
            if (p == null || p.isDead() || p.getEvolutionStage() == null || p.getEvolutionStage() == EvolutionStage.EGG || p.getPublicId() == null || p.notYetShown()) continue;   // 낙서 단계의 사람 그림은 남의 화면에 나가지 않는다
            found.add(p);
        }
        found.sort(Comparator.comparingInt(p -> Math.abs(stageOf(p) - grown)));   // 같은 거리면 섞은 차례 그대로
        List<Opponent> out = new ArrayList<>();
        for (Tamagotchi p : found) {
            if (out.size() >= MEETS) break;
            if (blocks.existsByUserIdAndBlockedUserId(p.getUser().getId(), me)) continue;   // 나를 차단한 사람
            DuelFighters.Me m = DuelFighters.me(profiles.profile(p), table);
            if (m == null) continue;
            List<String> cards = invasionStates.findByUserId(p.getUser().getId())
                    .filter(st -> p.getPublicId().equals(st.getPetPublicId())).map(InvasionState::cardList).orElse(List.of());
            out.add(new Opponent(foeOf(p), m.with(deck(cards, m.player().body()), "allin")));
        }
        Set<String> used = new HashSet<>();
        List<SparRoster.Enemy> roster = SparRoster.all().stream().filter(e -> !e.boss()).toList();
        while (out.size() < MEETS && used.size() < roster.size()) {
            SparRoster.Enemy e = roster.get(r.nextInt(roster.size()));
            if (!used.add(e.id())) continue;
            int stage = Math.max(0, Math.min(2, grown + (r.nextDouble() < SAME_STAGE ? 0 : r.nextBoolean() ? -1 : 1)));
            out.add(bot(e, stage, myCards, table));
        }
        return out;
    }

    private static int stageOf(Tamagotchi p) {
        return switch (p.getEvolutionStage()) {
            case ADULT -> 2;
            case CHILD -> 1;
            default -> 0;
        };
    }

    private static Foe foeOf(Tamagotchi p) {
        String facing = switch (p.getEvolutionStage()) {
            case ADULT -> p.getAdultFacing();
            case CHILD -> p.getChildFacing();
            default -> p.getBabyFacing();
        };
        return new Foe(p.getName(), PetImageUrls.of(p.getCurrentImageKey()), p.isStarter() ? p.getStarterId() : null, stageOf(p),
                "left".equals(facing) || "right".equals(facing) ? facing : null);
    }

    /**
     * 스파링 상대 한 마리를 겨룰 수 있는 끄적이로: 떨어뜨리는 잉크 두 개를 계보로, 몸 · 계열은 그 잉크의 것, 키운 방향 · 가방은 그 상대의 이름으로 정한다
     * (같은 상대는 늘 같은 끄적이다). 그림은 스파링 그림.
     * cards: 가방의 장수 — 내 가방만큼만 든다 (응원카드가 두 장뿐인 갓 태어난 끄적이가 다섯 장을 든 상대에게 늘 지지 않게. 적어도 한 장)
     */
    static Opponent bot(SparRoster.Enemy e, int stage, int cards, DuelInkTable table) {
        Random br = new Random(mix(e.id().hashCode(), 31));
        List<String> inks = e.drops().stream().filter(id -> table.skill(id) != null).limit(2).toList();
        String ink1 = inks.isEmpty() ? null : inks.get(0), ink2 = inks.size() < 2 ? null : inks.get(1);
        List<GrowStats> grown = new ArrayList<>();
        double might = 2 + br.nextInt(4), weight = 2 + br.nextInt(4), speed = 2 + br.nextInt(4);
        for (int st = 0; st < 3; st++) {
            grown.add(new GrowStats(might, weight, speed));
            might += 1 + br.nextInt(5);
            weight += 1 + br.nextInt(5);
            speed += 1 + br.nextInt(5);
        }
        DuelistStats.Stats s = DuelistStats.duelistStats(table, new DuelistStats.Profile(Arrays.asList(ink1, ink2), grown, false), new DuelFx[]{null, null, null});
        LandCatalog.Ink latest = LandCatalog.ink(ink2 != null ? ink2 : ink1 == null ? "" : ink1).orElse(null);
        String body = latest != null && latest.body() != null ? latest.body().name() : "NONE";
        String fam = latest != null && latest.family() != null ? DuelFighters.FAM_OF_INK.getOrDefault(latest.family(), "") : "";
        List<String> pool = new ArrayList<>(DuelRules.CARDS.keySet().stream().sorted().filter(c -> {
            if (!DuelRules.bagCard(c)) return false;
            String need = DuelRules.card(c).body();
            return need == null || need.equals(body);
        }).toList());
        Collections.shuffle(pool, br);
        JudgePlayer player = new JudgePlayer(List.of(s.types()), List.of(s.sv()), s.ink(), null, s.noZero(), s.inkMatch(), body, "", fam,
                List.copyOf(pool.subList(0, Math.min(Math.max(1, Math.min(5, cards)), pool.size()))), stage, "allin", null, Arrays.asList(s.fx()), Arrays.asList(s.inkFam()), Arrays.asList(s.inkRegion()));
        return new Opponent(new Foe(e.name(), PetImageUrls.of(e.imageKey()), null, stage, null), player);
    }

    private static int wins(Stored d) {
        return (int) d.meets().stream().filter(Meet::won).count();
    }

    private Day view(AwayState s) {
        Stored d = read(s.getStoryJson());
        String day = s.getDay() == null ? "" : s.getDay().toString();
        if (d == null) return new Day(day, List.of(), null, true);
        return new Day(day, d.meets(), d.found() == null ? null : rules.card(d.found()), s.isSeen());
    }

    /** 씨앗 섞기 (이웃한 씨앗끼리 첫 숫자가 닮지 않게) */
    static long mix(long seed, long salt) {
        long x = seed * 0x9E3779B97F4A7C15L + salt * 0xBF58476D1CE4E5B9L;
        x ^= x >>> 31;
        x *= 0x94D049BB133111EBL;
        return x ^ (x >>> 29);
    }

    private static String write(Stored d) {
        try {
            return JSON.writeValueAsString(d);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("하루 이야기를 적지 못했어요", e);
        }
    }

    private static Stored read(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            return JSON.readValue(json, Stored.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("하루 이야기를 읽지 못했어요", e);
        }
    }
}
