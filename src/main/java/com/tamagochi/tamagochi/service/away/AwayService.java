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

@Slf4j
@Service
@ConditionalOnProperty(name = {"tamagotchi.invasion.enabled", "tamagotchi.away.enabled"}, havingValue = "true")
public class AwayService {
    static final int MEETS = 3;
    static final double FOUND_PER_WIN = 0.15;
    static final double SAME_STAGE = 0.7;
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
    private final DuelProfileService profiles;
    private volatile Clock clock;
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

    public Day devNew(User user, Boolean card) {
        if (!devEnabled) throw new CodedException("AWAY_DEV_OFF", "쓸 수 없는 기능이에요.");
        InvasionViews.Home home = ready(user);
        return locked(user, (s, pet, now) -> {
            s.fill(now.toLocalDate(), write(make(user, pet, home, now.toLocalDate(), System.nanoTime(), card, now)), now);
            return view(s);
        });
    }

    private interface Work<T> {
        T run(AwayState state, Tamagotchi pet, LocalDateTime now);
    }

    private InvasionViews.Home ready(User user) {
        try {
            return invasion.home(user);
        } catch (CodedException e) {
            throw new CodedException("AWAY_NOT_READY", "아직 들려줄 이야기가 없어요.");
        }
    }

    private <T> T locked(User user, Work<T> work) {
        Long userId = user.getId();
        if (!states.existsByUserId(userId)) {
            try {
                tx.executeWithoutResult(st -> states.saveAndFlush(AwayState.blank(userId, LocalDateTime.now(clock))));
            } catch (DataIntegrityViolationException e) {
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
            if (owned.size() >= rules.maxCards()) {
                int floor = rules.strength(rules.weakest(owned));
                offer.removeIf(c -> rules.strength(c) <= floor);
            }
            if (!offer.isEmpty()) found = offer.get(r.nextInt(offer.size()));
        }
        return new Stored(meets, found);
    }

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
            if (p == null || p.isDead() || p.getEvolutionStage() == null || p.getEvolutionStage() == EvolutionStage.EGG || p.getPublicId() == null || p.notYetShown()) continue;
            found.add(p);
        }
        found.sort(Comparator.comparingInt(p -> Math.abs(stageOf(p) - grown)));
        List<Opponent> out = new ArrayList<>();
        for (Tamagotchi p : found) {
            if (out.size() >= MEETS) break;
            if (blocks.existsByUserIdAndBlockedUserId(p.getUser().getId(), me)) continue;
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
