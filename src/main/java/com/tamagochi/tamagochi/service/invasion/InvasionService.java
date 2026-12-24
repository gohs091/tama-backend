package com.tamagochi.tamagochi.service.invasion;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamagochi.tamagochi.domain.battle.BattleSkill;
import com.tamagochi.tamagochi.domain.economy.MasteryRules;
import com.tamagochi.tamagochi.domain.economy.SkillMastery;
import com.tamagochi.tamagochi.domain.invasion.InvasionRules;
import com.tamagochi.tamagochi.domain.invasion.BuyBackPrice;
import com.tamagochi.tamagochi.domain.invasion.InvasionState;
import com.tamagochi.tamagochi.domain.owndoodle.OwnDoodle;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionRules;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.SickRules;
import com.tamagochi.tamagochi.domain.tamagotchi.StarterCatalog;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.economy.SkillMasteryRepository;
import com.tamagochi.tamagochi.repository.invasion.InvasionStateRepository;
import com.tamagochi.tamagochi.repository.owndoodle.OwnDoodleRepository;
import com.tamagochi.tamagochi.service.battle.BattleSkillService;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.invasion.InvasionViews.Fight;
import com.tamagochi.tamagochi.service.invasion.InvasionViews.Foe;
import com.tamagochi.tamagochi.service.invasion.InvasionViews.Home;
import com.tamagochi.tamagochi.service.invasion.InvasionViews.Mastered;
import com.tamagochi.tamagochi.service.invasion.InvasionViews.PowerView;
import com.tamagochi.tamagochi.service.invasion.InvasionViews.ResultView;
import com.tamagochi.tamagochi.service.invasion.InvasionViews.QuestView;
import com.tamagochi.tamagochi.service.point.PointService;
import com.tamagochi.tamagochi.service.tamagotchi.TamagotchiService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@ConditionalOnProperty(name = "tamagotchi.invasion.enabled", havingValue = "true")
public class InvasionService {
    static final String BOSS_ART = "boss";

    static final ObjectMapper JSON = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    static final int MAX_RUN = 6000;
    static final int MAX_REQUEST_ID = 64;
    static final String LOCK_FIGHT = "FIGHT";
    static final String LOCK_EVOLVE = "EVOLVE";
    private static final BattleSkill PLAIN_SKILL = new BattleSkill("slash", "한 방", List.of("#ff9f1c", "#3a2a20", "#fff3d6"), "spark");

    private final InvasionStateRepository states;
    private final TamagotchiRepository pets;
    private final TamagotchiService tamagotchiService;
    private final PointService points;
    private final OwnDoodleRepository ownDoodles;
    private final InvasionRules rules;
    private final SkillMasteryRepository masteries;
    private final MasteryRules masteryRules;
    private volatile Clock clock;
    private final TransactionTemplate tx;
    private volatile int intervalSeconds;
    private final boolean rushEnabled;

    public InvasionService(InvasionStateRepository states, TamagotchiRepository pets, TamagotchiService tamagotchiService, PointService points,
                           OwnDoodleRepository ownDoodles, InvasionRules rules, SkillMasteryRepository masteries, MasteryRules masteryRules, Clock clock, PlatformTransactionManager txManager,
                           @Value("${tamagotchi.invasion.interval-seconds:0}") int intervalSeconds,
                           @Value("${tamagotchi.invasion.rush-enabled:false}") boolean rushEnabled) {
        this.states = states;
        this.pets = pets;
        this.tamagotchiService = tamagotchiService;
        this.points = points;
        this.ownDoodles = ownDoodles;
        this.rules = rules;
        this.masteries = masteries;
        this.masteryRules = masteryRules;
        this.clock = clock;
        this.tx = new TransactionTemplate(txManager);
        this.intervalSeconds = Math.max(0, intervalSeconds);
        this.rushEnabled = rushEnabled;
    }

    Clock clock() {
        return clock;
    }

    void useClock(Clock clock) {
        this.clock = clock;
    }

    int interval() {
        return intervalSeconds;
    }

    void useInterval(int seconds) {
        this.intervalSeconds = Math.max(0, seconds);
    }

    private interface Work<T> {
        T run(InvasionState state, Tamagotchi pet, LocalDateTime now);
    }

    private record Settled(ResultView result, Integer stolen) {}

    public Home home(User user) {
        return locked(user, (s, pet, now) -> view(s, pet, now, 0));
    }

    public Fight fight(User user) {
        return fight(user, false);
    }

    public Fight fight(User user, boolean bonus) {
        return fight(user, bonus, false);
    }

    public Fight fight(User user, boolean bonus, boolean manual) {
        return fight(user, bonus, manual, false);
    }

    public Fight fight(User user, boolean bonus, boolean manual, boolean early) {
        return fight(user, bonus, manual, early, false);
    }

    public Fight fight(User user, boolean bonus, boolean manual, boolean early, boolean corner) {
        return locked(user, (s, pet, now) -> {
            if (!InvasionState.WAIT.equals(s.getPhase())) throw new CodedException("INVASION_NOT_DUE", "지금은 맞설 침공이 없어요.");
            if (s.isFighting()) {
                if (manual) s.manualFight();
                if (corner) s.cornerFight();
                return fightView(s, pet, read(s.getFightJson()));
            }
            boolean called = early && manual && !bonus;
            if (bonus ? !bonusDue(s, now) : !called && now.isBefore(s.getNextAt())) throw new CodedException("INVASION_NOT_DUE", "아직 침공이 오지 않았어요.");
            InvasionRules.Dept dept = bonus ? rules.bonusDept(s.getUserId(), now.toLocalDate()) : rules.dept(s.getUserId(), s.getRuns(), s.getWins());
            InvasionRules.Fight f = rules.fight(dept, stageOf(pet), s.getWins(), s.cardList(), s.passiveLevels(),
                    pet.digested(), pet.sick(now).ill());
            s.openFight(write(f), bonus ? InvasionState.BONUS : InvasionState.DAILY, now);
            if (manual) s.manualFight();
            if (corner) s.cornerFight();
            if (called && now.isBefore(s.getNextAt())) log.info("침공 먼저 맞서기 - user={}, 원래 시각 {}", s.getUserId(), s.getNextAt());
            log.info("침공 맞서기 - user={}, {} {} · 내 {}{} 대 악당 {} · 카드 {}장", s.getUserId(), f.deptId(), rules.rank(s.getWins()), f.myBase(), f.sick() ? "(아픔, 원래 " + f.fullBase() + ")" : "", f.foeBase(), f.cards().size());
            return fightView(s, pet, f);
        });
    }

    public Home finish(User user, int taps) {
        return finish(user, taps, null);
    }

    public Home finish(User user, int taps, List<Integer> burstAt) {
        return finish(user, taps, burstAt, null);
    }

    public Home finish(User user, int taps, List<Integer> burstAt, List<Integer> tapsByAct) {
        return locked(user, (s, pet, now) -> {
            ResultView result = s.isFighting() ? settle(s, pet, taps, burstAt, tapsByAct, now) : null;
            return view(s, pet, now, result == null ? 0 : result.ink(), result);
        });
    }

    public Home night(User user, boolean won, String run) {
        return night(user, won, run, false);
    }

    public Home night(User user, boolean won, String run, boolean corner) {
        String json = cleanRun(run);
        return locked(user, (s, pet, now) -> {
            if (!s.isFighting()) return view(s, pet, now, 0);
            if (corner) s.cornerFight();
            Settled settled = settleManual(s, pet, won, json, now);
            return view(s, pet, now, settled.result().ink(), settled.result(), settled.stolen());
        });
    }

    public Home buyCornerItem(User user, String requestId) {
        if (requestId == null || requestId.isBlank() || requestId.length() > MAX_REQUEST_ID) throw new CodedException("BAD_REQUEST_ID", "요청 번호가 없거나 너무 길어요.");
        String payKey = "invasion-corner-item-" + user.getId() + "-" + requestId;
        return locked(user, (s, pet, now) -> {
            if (points.isRecorded(payKey)) return view(s, pet, now, 0);
            if (!s.isCornered()) throw new CodedException("INVASION_NOT_CORNERED", "몰렸을 때만 살 수 있어요.");
            if (s.cornerItemsBought() >= rules.cornerItemMax()) throw new CodedException("INVASION_CORNER_ITEM_MAX", "이번에는 더 살 수 없어요.");
            if (points.getWallet(user).getBalance() < rules.cornerItemPrice()) throw new CodedException("NOT_ENOUGH_INK", "잉크가 모자라요.");
            points.useOnce(user, rules.cornerItemPrice(), payKey);
            s.boughtCornerItem(now);
            log.info("침공 몰림 아이템 - user={}, {}/{} · 잉크 {}", s.getUserId(), s.cornerItemsBought(), rules.cornerItemMax(), rules.cornerItemPrice());
            return view(s, pet, now, 0);
        });
    }

    public Home reward(User user, String run) {
        String json = cleanRun(run);
        return locked(user, (s, pet, now) -> {
            if (InvasionState.PICK.equals(s.getPhase())) {
                if (json != null) s.saveSkillRun(json, now);
                s.rewarded(nextAfter(now), now);
            }
            return view(s, pet, now, 0);
        });
    }

    public Home saveRun(User user, String run) {
        String json = cleanRun(run);
        return locked(user, (s, pet, now) -> {
            if (json != null && !s.isFighting() && InvasionState.WAIT.equals(s.getPhase())) s.saveSkillRun(json, now);
            return view(s, pet, now, 0);
        });
    }

    public Home skipBonus(User user) {
        return locked(user, (s, pet, now) -> {
            if (!s.isFighting()) s.clearBonus(now);
            return view(s, pet, now, 0);
        });
    }

    public Home ackNotice(User user) {
        return locked(user, (s, pet, now) -> {
            s.clearNotice(now);
            return view(s, pet, now, 0);
        });
    }

    public Home postpone(User user) {
        return locked(user, (s, pet, now) -> {
            if (canPostpone(s, now)) {
                LocalDateTime from = s.getNextAt().isAfter(now) ? s.getNextAt() : now;
                s.postponeTo(rules.afterQuiet(from.plusSeconds(rules.postponeSeconds())), now);
                log.info("침공 미루기 - user={}, 다음 {}", s.getUserId(), s.getNextAt());
            }
            return view(s, pet, now, 0);
        });
    }

    public Home pick(User user, String card) {
        return locked(user, (s, pet, now) -> {
            if (InvasionState.PICK.equals(s.getPhase()) && card != null && s.offerList().contains(card)) {
                if (s.isOfferBonus()) s.pickedBonus(card, rules.maxCards(), now);
                else s.picked(card, rules.maxCards(), nextAfter(now), now);
            }
            return view(s, pet, now, 0);
        });
    }

    private static boolean buyable(Tamagotchi pet) {
        return pet.isOwnDoodle();
    }

    public BuyBackPrice buyBackPrice(User user) {
        return locked(user, (s, pet, now) -> InvasionState.CAPTURED.equals(s.getPhase()) && buyable(pet) ? BuyBackPrice.of(pet.getEvolutionStage()) : null);
    }

    public Home buyBack(User user, String pay) {
        boolean red = !"black".equals(pay);
        return locked(user, (s, pet, now) -> {
            if (!InvasionState.CAPTURED.equals(s.getPhase()) || !buyable(pet)) throw new CodedException("INVASION_NOT_CAPTURED", "잡혀간 끄적이가 없어요.");
            EvolutionStage reached = pet.getEvolutionStage();
            String key = keyOf(pet);
            OwnDoodle own = null;
            if (pet.isOwnDoodle()) {
                own = ownDoodles.findByPublicId(pet.getOwnDoodleId()).filter(d -> d.getUserId().equals(user.getId()))
                        .orElseThrow(() -> new CodedException("OWN_DOODLE_NOT_FOUND", "그 끄적이를 찾지 못했어요."));
            }
            BuyBackPrice price = BuyBackPrice.of(reached);
            String payKey = "buyback-" + pet.getPublicId() + "-" + s.getFights();
            if (red) {
                if (points.getWallet(user).redInkBalance() < price.red()) throw new CodedException("NOT_ENOUGH_RED_INK", "붉은 잉크가 모자라요.");
                points.useRedInk(user, price.red(), payKey);
            } else {
                if (points.getWallet(user).getBalance() < price.black()) throw new CodedException("NOT_ENOUGH_INK", "잉크가 모자라요.");
                points.usePoint(user, price.black(), payKey);
            }
            Tamagotchi egg = tamagotchiService.reset(user);
            if (own != null) egg.adoptOwnDoodle(own);
            else egg.adoptStarter(key);
            egg.cheapEvolveUpTo(reached);
            s.startRun(egg.getPublicId(), key, rules.firstCards(s.passiveLevels()), null, now);
            log.info("침공 되사 오기 - user={}, {} ({} 에서 잡혀감), {} {}", s.getUserId(), key, reached, red ? "붉은 잉크" : "검은 잉크", red ? price.red() : price.black());
            return view(s, egg, now, 0);
        });
    }

    public Home restart(User user, String starterId) {
        String ownId = InvasionState.ownIdOf(starterId);
        if (ownId == null && !StarterCatalog.has(starterId)) throw new IllegalArgumentException("모르는 스타팅 끄적이예요.");
        return locked(user, (s, pet, now) -> {
            boolean fallen = InvasionState.FALLEN.equals(s.getPhase());
            if (!InvasionState.CAPTURED.equals(s.getPhase()) && !fallen) throw new CodedException("INVASION_NOT_CAPTURED", "잡혀갔을 때만 다시 시작할 수 있어요.");
            if (fallen && ownId == null) throw new CodedException("INVASION_DRAW_FIRST", "알 속 아이를 먼저 그려 주세요.");
            OwnDoodle own = null;
            if (ownId != null) {
                own = ownDoodles.findByPublicId(ownId).filter(d -> d.getUserId().equals(user.getId()))
                        .orElseThrow(() -> new CodedException("OWN_DOODLE_NOT_FOUND", "그 끄적이를 찾지 못했어요."));
                if (!own.isReady()) throw new CodedException("OWN_DOODLE_NOT_READY", "아직 그리는 중이에요.");
            }
            Tamagotchi egg = tamagotchiService.reset(user);
            if (own != null) egg.adoptOwnDoodle(own);
            else egg.adoptStarter(starterId);
            s.startRun(egg.getPublicId(), starterId, rules.firstCards(s.passiveLevels()), null, now);
            log.info("침공 다시 시작 - user={}, starter={}, 별 {}", s.getUserId(), starterId, s.getStars());
            return view(s, egg, now, 0);
        });
    }

    public boolean gift(User user, String card) {
        if (card == null || !rules.knows(card)) return false;
        return locked(user, (s, pet, now) -> {
            List<String> mine = s.cardList();
            if (mine.size() < rules.maxCards()) return s.gift(card, null, now);
            String weakest = rules.weakest(mine);
            return rules.strength(card) > rules.strength(weakest) && s.gift(card, weakest, now);
        });
    }

    public Home learn(User user, String passive) {
        return locked(user, (s, pet, now) -> {
            Map<String, Integer> levels = s.passiveLevels();
            if (rules.canLearn(levels, s.getStars(), passive)) {
                int cost = rules.nextCost(levels, passive);
                levels.put(passive, rules.level(levels, passive) + 1);
                s.setPassives(levels, s.getStars() - cost, now);
            }
            return view(s, pet, now, 0);
        });
    }

    public Home unlearn(User user) {
        return locked(user, (s, pet, now) -> {
            s.setPassives(Map.of(), s.getStars() + rules.spentStars(s.passiveLevels()), now);
            return view(s, pet, now, 0);
        });
    }

    public Mastered master(User user, String skill, Integer level) {
        if (!masteryRules.knows(skill)) throw new CodedException("BAD_SKILL", "단련할 수 없는 기술이에요.");
        if (level == null || level < 1) throw badLevel();
        return locked(user, (s, pet, now) -> {
            int have = masteryOf(user.getId()).get(skill);
            if (level > have) raise(user, s, pet, skill, have, level, now);
            return new Mastered(masteryOf(user.getId()), masteryLock(s, pet, now), points.getWallet(user).getBalance());
        });
    }

    private void raise(User user, InvasionState s, Tamagotchi pet, String skill, int have, int level, LocalDateTime now) {
        if (have >= masteryRules.max()) throw new CodedException("MASTERY_MAX", "끝까지 단련한 기술이에요.");
        if (level != have + 1) throw badLevel();
        String lock = masteryLock(s, pet, now);
        if (LOCK_FIGHT.equals(lock)) throw new CodedException("MASTERY_LOCKED_FIGHT", "오늘 침공을 치른 뒤에 단련할 수 있어요.");
        if (LOCK_EVOLVE.equals(lock)) throw new CodedException("MASTERY_LOCKED_EVOLVE", "진화를 먼저 해 주세요.");
        int cost = masteryRules.cost(level);
        if (points.getWallet(user).getBalance() < cost) throw new CodedException("NOT_ENOUGH_INK", "잉크가 모자라요.");
        points.useOnce(user, cost, "mastery-" + user.getId() + "-" + skill + "-" + level);
        SkillMastery mastery = masteries.findById(user.getId()).orElseGet(() -> new SkillMastery(user.getId()));
        mastery.raise(skill, level, now);
        masteries.save(mastery);
        log.info("기술 단련 - user={}, {} {}단계 · 잉크 {}", user.getId(), skill, level, cost);
    }

    private static CodedException badLevel() {
        return new CodedException("BAD_LEVEL", "단련은 한 단계씩 할 수 있어요.");
    }

    private Map<String, Integer> masteryOf(Long userId) {
        return masteryRules.levels(masteries.findById(userId).map(SkillMastery::levelMap).orElse(Map.of()));
    }

    private String masteryLock(InvasionState s, Tamagotchi pet, LocalDateTime now) {
        if (!now.toLocalDate().equals(s.getFoughtOn()) || invasionLeftToday(s, now)) return LOCK_FIGHT;
        boolean evolveFirst = pet.isInEvolutionZone() && pet.evolveInk(EvolutionRules.next(pet.getEvolutionStage())) > 0;
        return evolveFirst ? LOCK_EVOLVE : null;
    }

    private boolean invasionLeftToday(InvasionState s, LocalDateTime now) {
        if (s.isFighting() && !s.isBonusFight()) return true;
        LocalDateTime next = InvasionState.WAIT.equals(s.getPhase()) && s.getNextAt() != null ? s.getNextAt() : nextAfter(now);
        return !next.toLocalDate().isAfter(now.toLocalDate());
    }

    public Home claim(User user, String questId) {
        return locked(user, (s, pet, now) -> {
            InvasionRules.Quest quest = rules.quests().stream().filter(q -> q.id().equals(questId)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("모르는 퀘스트예요."));
            if (s.claimedList().contains(quest.id())) throw new IllegalStateException("이미 받은 보상이에요.");
            if (questValue(s, quest) < quest.goal()) throw new IllegalStateException("아직 끝내지 않은 퀘스트예요.");
            s.claim(quest.id(), now);
            if (quest.ink() > 0) points.earnPoint(user, quest.ink(), "invasion-quest-" + user.getId() + "-" + quest.id());
            log.info("침공 퀘스트 보상 - user={}, quest={}, 잉크 {}", user.getId(), quest.id(), quest.ink());
            return view(s, pet, now, quest.ink());
        });
    }

    public Home devCondition(User user, Integer digested, Integer strength) {
        if (!rushEnabled) throw new CodedException("INVASION_RUSH_OFF", "쓸 수 없는 기능이에요.");
        return locked(user, (s, pet, now) -> {
            pet.devCondition(digested, strength, now);
            return view(s, pet, now, 0);
        });
    }

    public Home rush(User user) {
        return rush(user, false);
    }

    public Home rush(User user, boolean bonus) {
        if (!rushEnabled) throw new CodedException("INVASION_RUSH_OFF", "쓸 수 없는 기능이에요.");
        return locked(user, (s, pet, now) -> {
            if (InvasionState.WAIT.equals(s.getPhase()) && !s.isFighting()) {
                if (bonus) s.rollBonus(now.toLocalDate(), now, now);
                else s.schedule(now, now);
            }
            return view(s, pet, now, 0);
        });
    }

    private <T> T locked(User user, Work<T> work) {
        Long userId = user.getId();
        ready(pets.findActiveByUserId(userId).orElse(null));
        if (!states.existsByUserId(userId)) {
            try {
                tx.executeWithoutResult(st -> states.saveAndFlush(InvasionState.blank(userId, LocalDateTime.now(clock))));
            } catch (DataIntegrityViolationException e) {
            }
        }
        return tx.execute(st -> {
            InvasionState s = states.lockByUserId(userId).orElseThrow(() -> new IllegalStateException("침공 기록을 찾지 못했어요."));
            Tamagotchi pet = ready(pets.findActiveByUserId(userId).orElse(null));
            LocalDateTime now = LocalDateTime.now(clock);
            sync(s, pet, now);
            return work.run(s, pet, now);
        });
    }

    private static Tamagotchi ready(Tamagotchi pet) {
        if (pet == null || !pet.isReadyMade() || pet.isDead() || pet.getEvolutionStage() == EvolutionStage.EGG) {
            throw new CodedException("INVASION_NOT_READY", "아직 침공이 오지 않아요.");
        }
        return pet;
    }

    private void sync(InvasionState s, Tamagotchi pet, LocalDateTime now) {
        Map<String, Integer> levels = s.passiveLevels();
        if (!pet.getPublicId().equals(s.getPetPublicId())) {
            boolean had = s.getPetPublicId() != null;
            s.startRun(pet.getPublicId(), keyOf(pet), rules.firstCards(levels), nextAfter(now), now);
            if (had) s.note(InvasionState.NOTICE_NEW_PET, now);
        }
        if (s.getNextAt() == null) s.schedule(nextAfter(now), now);
        boolean manual = s.isManualFight();
        if (s.isFighting() && s.getFightStartedAt().plusSeconds(manual ? rules.manualGraceSeconds() : rules.fightGraceSeconds()).isBefore(now)) {
            log.info("침공 판을 끝내지 않고 나갔다 - user={}: {}", s.getUserId(), manual ? "기술 싸움을 두고 나갔다, 진 것으로 결판" : "한 번도 안 두드린 것으로 결판");
            boolean bonus = s.isBonusFight();
            ResultView r = manual ? settleManual(s, pet, false, null, now).result() : settle(s, pet, 0, null, null, now);
            s.note(InvasionState.leftNotice(bonus, r.won()), now);
        }
        LocalDate today = now.toLocalDate();
        if (!today.equals(s.getBonusDay()) && !s.isFighting()) s.rollBonus(today, rules.bonusAt(s.getUserId(), today, levels), now);
    }

    private static String keyOf(Tamagotchi pet) {
        return pet.isStarter() ? pet.getStarterId() : InvasionState.OWN + pet.getOwnDoodleId();
    }

    private LocalDateTime nextAfter(LocalDateTime now) {
        return rules.nextInvasion(now, intervalSeconds);
    }

    private boolean bonusDue(InvasionState s, LocalDateTime now) {
        return InvasionState.WAIT.equals(s.getPhase()) && s.getBonusAt() != null && now.toLocalDate().equals(s.getBonusDay()) && !now.isBefore(s.getBonusAt());
    }

    private boolean canPostpone(InvasionState s, LocalDateTime now) {
        return InvasionState.WAIT.equals(s.getPhase()) && !s.isFighting() && !s.isPostponed() && s.getNextAt() != null
                && !s.getNextAt().isAfter(now.plusSeconds(rules.soonSeconds()));
    }

    private ResultView settle(InvasionState s, Tamagotchi pet, int taps, List<Integer> burstAt, List<Integer> tapsByAct, LocalDateTime now) {
        InvasionRules.Fight f = read(s.getFightJson());
        long elapsed = Duration.between(s.getFightStartedAt(), now).toMillis();
        InvasionRules.Result r = f.acts() != null && !f.acts().isEmpty() && tapsByAct != null
                ? InvasionRules.actsResult(f, rules.capActTaps(f, tapsByAct, elapsed))
                : rules.result(f, Math.max(0, Math.min(rules.tapCap(f, elapsed), taps)), burstAt);
        Map<String, Integer> levels = s.passiveLevels();
        long seed = s.getUserId() * 1_000_003L + s.getRuns() * 10_007L + s.getWins() * 101L + s.getFights() + 7701;
        if (s.isBonusFight()) {
            List<String> offer = r.won() ? rules.bonusOffer(seed, s.getStarterId(), s.cardList(), levels) : List.of();
            int ink = r.won() ? rules.bonusInk() : 0;
            LocalDate day = s.getBonusDay();
            s.bonusDone(offer, now);
            if (ink > 0 && pet.getUser() != null) points.earnPoint(pet.getUser(), ink, "invasion-bonus-" + s.getUserId() + "-" + day);
            log.info("덤 침공 결과 - user={}, 연타 {} · {} 대 {} · {}{}", s.getUserId(), taps, r.myPow(), r.foePow(), r.won() ? "이김 · 잉크 " + ink : "짐", offer.isEmpty() ? "" : " · 카드 고르기");
            return new ResultView("bonus", r.won(), ink, !offer.isEmpty());
        }
        if (r.won() && rules.isBoss(s.getWins()) && pet.isStarter() && !s.isBossBeaten()) {
            s.fallen(rules.stars(s.getWins(), f.stage(), levels), now);
            log.info("침공 결과 - user={}, 사장을 이겼다 · 스타팅이 쓰러짐 ({} 대 {})", s.getUserId(), r.myPow(), r.foePow());
            return new ResultView("boss", true, 0, false);
        }
        if (r.won()) {
            s.defended(rules.offer(seed, s.getStarterId(), s.cardList(), levels), f.stage(), !f.cards().isEmpty() && r.burst() == f.cards().size(), now);
        } else {
            s.captured(rules.stars(s.getWins(), f.stage(), levels), now);
        }
        log.info("침공 결과 - user={}, 연타 {} · 터진 카드 {}/{} · {} 대 {} · {}", s.getUserId(), taps, r.burst(), f.cards().size(), r.myPow(), r.foePow(), r.won() ? "지켜 냄" : "잡혀감");
        return new ResultView("daily", r.won(), 0, r.won());
    }

    private Settled settleManual(InvasionState s, Tamagotchi pet, boolean won, String run, LocalDateTime now) {
        Map<String, Integer> levels = s.passiveLevels();
        int stage = stageOf(pet);
        if (s.isBonusFight()) {
            int ink = won ? rules.bonusInk() : 0;
            String payKey = "invasion-bonus-" + s.getUserId() + "-" + s.getPetPublicId() + "-" + s.getFights();
            s.bonusDone(List.of(), now);
            if (run != null) s.saveSkillRun(run, now);
            if (ink > 0 && pet.getUser() != null) points.earnPoint(pet.getUser(), ink, payKey);
            log.info("덤 침공 결과(기술 싸움) - user={}, {}", s.getUserId(), won ? "이김 · 잉크 " + ink : "짐");
            return new Settled(new ResultView("bonus", won, ink, false), null);
        }
        int ink = won ? recordInk(s) : 0;
        String payKey = "invasion-win-" + s.getUserId() + "-" + s.getPetPublicId() + "-" + s.getFights();
        if (won && rules.isBoss(s.getWins()) && pet.isStarter() && !s.isBossBeaten()) {
            s.fallen(rules.stars(s.getWins(), stage, levels), now);
            if (ink > 0 && pet.getUser() != null) points.earnPoint(pet.getUser(), ink, payKey);
            log.info("침공 결과(기술 싸움) - user={}, 사장을 이겼다 · 스타팅이 쓰러짐 · 잉크 {}", s.getUserId(), ink);
            return new Settled(new ResultView("boss", true, ink, false), null);
        }
        if (!won && s.isCornerFight() && !s.isCornered()) {
            int stolen = steal(s, pet);
            s.cornered(nextAfter(now), now);
            if (run != null) s.saveSkillRun(run, now);
            log.info("침공 결과(기술 싸움) - user={}, {} {} · 몰림 · 빼앗긴 잉크 {}", s.getUserId(), rules.rank(s.getWins()), stage, stolen);
            return new Settled(new ResultView("daily", false, 0, false), stolen);
        }
        if (won) {
            s.defended(List.of(), stage, false, now);
            if (run != null) s.saveSkillRun(run, now);
            if (ink > 0 && pet.getUser() != null) points.earnPoint(pet.getUser(), ink, payKey);
        } else {
            s.captured(rules.stars(s.getWins(), stage, levels), now);
        }
        log.info("침공 결과(기술 싸움) - user={}, {} {} · {}", s.getUserId(), rules.rank(s.getWins()), stage, won ? "지켜 냄 · 잉크 " + ink : "잡혀감");
        return new Settled(new ResultView("daily", won, ink, won), null);
    }

    private int steal(InvasionState s, Tamagotchi pet) {
        if (pet.getUser() == null) return 0;
        int stolen = rules.cornerSteal(points.getWallet(pet.getUser()).getBalance());
        if (stolen > 0) points.useOnce(pet.getUser(), stolen, "invasion-steal-" + s.getUserId() + "-" + s.getPetPublicId() + "-" + s.getFights());
        return stolen;
    }

    private int recordInk(InvasionState s) {
        return s.getWins() + 1 > s.getBestStreak() ? rules.winInk(s.getWins()) : 0;
    }

    static String cleanRun(String run) {
        if (run == null || run.isBlank()) return null;
        if (run.length() > MAX_RUN) throw new IllegalArgumentException("판이 너무 커요.");
        try {
            com.fasterxml.jackson.databind.JsonNode node = JSON.readTree(run);
            if (node == null || !node.isObject()) throw new IllegalArgumentException("판을 읽지 못했어요.");
            return JSON.writeValueAsString(node);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("판을 읽지 못했어요.");
        }
    }

    private static int stageOf(Tamagotchi pet) {
        return switch (pet.getEvolutionStage()) {
            case ADULT -> 2;
            case CHILD -> 1;
            default -> 0;
        };
    }

    private Fight fightView(InvasionState s, Tamagotchi pet, InvasionRules.Fight f) {
        InvasionRules.Dept dept = rules.dept(f.deptId());
        String name = rules.isBoss(s.getWins()) ? rules.rank(s.getWins()) : dept.name() + " " + rules.rank(s.getWins());
        EvolutionStage stage = f.stage() >= 2 ? EvolutionStage.ADULT : f.stage() == 1 ? EvolutionStage.CHILD : EvolutionStage.BABY;
        BattleSkill mine = StarterCatalog.skill(s.getStarterId(), stage)
                .or(() -> pet.getEvolutionStage() == stage ? BattleSkillService.current(pet) : java.util.Optional.empty())
                .orElse(PLAIN_SKILL);
        return new Fight(new Foe(name, rules.isBoss(s.getWins()) ? BOSS_ART : dept.id()), "카트리지 " + name, f.stage(), f.foeStage(), List.of(f.myBase(), f.foeBase()), f.cards(), f.foeCards(),
                f.windowMs(), f.fullTaps(), List.of(mine, dept.skill()), f.sick(), f.fullBase() > 0 ? f.fullBase() : f.myBase(), s.isBonusFight(),
                f.acts() == null || f.acts().isEmpty() ? null : f.acts());
    }

    private int questValue(InvasionState s, InvasionRules.Quest q) {
        int v = switch (q.metric()) {
            case "total" -> s.getTotal();
            case "bestCards" -> s.getBestCards();
            case "bestStreak" -> s.getBestStreak();
            case "stage" -> s.getStageWin() >= q.arg() ? q.goal() : 0;
            case "perfect" -> s.isPerfect() ? q.goal() : 0;
            case "learned" -> s.isLearned() ? q.goal() : 0;
            default -> 0;
        };
        return Math.min(q.goal(), v);
    }

    private Home view(InvasionState s, Tamagotchi pet, LocalDateTime now, int granted) {
        return view(s, pet, now, granted, null);
    }

    private Home view(InvasionState s, Tamagotchi pet, LocalDateTime now, int granted, ResultView result) {
        return view(s, pet, now, granted, result, null);
    }

    private Home view(InvasionState s, Tamagotchi pet, LocalDateTime now, int granted, ResultView result, Integer stolen) {
        Map<String, Integer> levels = s.passiveLevels();
        InvasionRules.Dept dept = rules.dept(s.getUserId(), s.getRuns(), s.getWins());
        LocalDateTime next = s.getNextAt() != null ? s.getNextAt() : nextAfter(now);
        boolean bonus = InvasionState.WAIT.equals(s.getPhase()) && !s.isFighting() && s.getBonusAt() != null && now.toLocalDate().equals(s.getBonusDay());
        List<String> claimed = s.claimedList();
        List<QuestView> quests = new ArrayList<>();
        for (InvasionRules.Quest q : rules.quests()) quests.add(new QuestView(q.id(), q.name(), questValue(s, q), q.goal(), q.ink(), claimed.contains(q.id())));
        return new Home(s.runKey(), stageOf(pet), s.cardList().stream().map(rules::card).toList(),
                next.atZone(clock.getZone()).toInstant().toEpochMilli(), s.getWins(), dept.name(), rules.isBoss(s.getWins()) ? BOSS_ART : dept.id(), rules.rank(s.getWins()), rules.foeStage(s.getWins()),
                canPostpone(s, now), s.getPhase().toLowerCase(), s.offerList().stream().map(rules::card).toList(), s.getStars(), s.getGained(), levels,
                quests, s.isFighting(), granted, rules.passiveRule(), powerView(pet, levels, now),
                bonus ? s.getBonusAt().atZone(clock.getZone()).toInstant().toEpochMilli() : 0, s.isOfferBonus(), result,
                s.getNotice() == null ? null : s.getNotice().toLowerCase(), s.isBossBeaten(), s.isBossBeaten() && ownDoodles.countByUserId(s.getUserId()) == 0,
                Math.max(0, rules.bossAt() - s.getWins()), s.getSkillRun(), recordInk(s),
                s.isCornered(), s.cornerItemsBought(), rules.cornerItemMax(), rules.cornerItemPrice(), stolen,
                masteryOf(s.getUserId()), masteryRules.costs(), masteryLock(s, pet, now));
    }

    private PowerView powerView(Tamagotchi pet, Map<String, Integer> levels, LocalDateTime now) {
        SickRules.Sick sick = pet.sick(now);
        InvasionRules.Power p = rules.power(stageOf(pet), pet.digested(), sick.ill(), levels);
        return new PowerView(p.stageBase(), p.digestPlus(), p.full(), p.base(), sick.state().name().toLowerCase(), sick.mendLeftSeconds());
    }

    private static String write(InvasionRules.Fight f) {
        try {
            return JSON.writeValueAsString(f);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("침공 판을 적지 못했어요", e);
        }
    }

    private static InvasionRules.Fight read(String json) {
        try {
            return JSON.readValue(json, InvasionRules.Fight.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("침공 판을 읽지 못했어요", e);
        }
    }
}
