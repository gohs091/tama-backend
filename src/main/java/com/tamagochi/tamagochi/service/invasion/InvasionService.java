package com.tamagochi.tamagochi.service.invasion;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamagochi.tamagochi.domain.battle.BattleSkill;
import com.tamagochi.tamagochi.domain.invasion.InvasionRules;
import com.tamagochi.tamagochi.domain.invasion.BuyBackPrice;
import com.tamagochi.tamagochi.domain.invasion.InvasionState;
import com.tamagochi.tamagochi.domain.owndoodle.OwnDoodle;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.SickRules;
import com.tamagochi.tamagochi.domain.tamagotchi.StarterCatalog;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.invasion.InvasionStateRepository;
import com.tamagochi.tamagochi.repository.owndoodle.OwnDoodleRepository;
import com.tamagochi.tamagochi.service.battle.BattleSkillService;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.invasion.InvasionViews.Fight;
import com.tamagochi.tamagochi.service.invasion.InvasionViews.Foe;
import com.tamagochi.tamagochi.service.invasion.InvasionViews.Home;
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

/**
 * 침공 (2026-12-03 주인: "광장이 아니라 홈에서 끝나는 앱"). 스타팅 끄적이를 키우는 사람에게 카트리지 주식회사가 정해진 때에 쳐들어온다.
 * <pre>
 *   2026-12-22 주인: 침공의 싸움을 기술을 고르는 싸움으로 전면 교체했다. 새 앱은 맞서기(fight, manual) → 앱에서 차례마다 기술을 골라 싸움 → 끝(night: 이겼나 · 싸움 뒤의 판)
 *     → 지켜 냈다(PICK): 앱이 내놓은 보상 셋 중 하나를 골라 알린다(reward: 보상이 든 판) → 다시 기다린다. 판(체력 · SP · 기술 · 부적)은 skill_run 에 둔다.
 *     시각 · 미루기 · 잡혀감 · 되사 오기 · 사장 뒤의 알은 그대로다. 아래의 연타 응원 길(finish · pick)은 예전 앱을 위해 남겨 둔다.
 *   기다린다(WAIT) → 매일 저녁 8시에 침공 → 맞서기(fight) → 연타 응원 → 끝내기(finish: 두드린 수)
 *     → 지켜 냈다(PICK): 응원카드 한 장을 골라(pick) 다시 기다린다. 악당의 직급이 오른다
 *     → 잡혀갔다(CAPTURED): 별을 받아 패시브를 찍고(learn), 다시 시작(restart: 끄적이가 새 알이 된다)
 *     → 사장을 처음 이긴 스타팅(FALLEN): 상처로 쓰러지고 알이 남는다. 그 알에 나만의 끄적이를 그려(처음 한 마리는 값 없음) restart(own:…) 로 2부를 시작한다
 * </pre>
 * - 덤 침공(기습): 가끔 낮에 한 번 더 온다. 져도 잡혀가지 않고 악당도 세지지 않는다. 이기면 검은 잉크를 받고, 때때로 높은 등급 응원카드를 고른다.
 *   그날 안 맞서면 사라진다. 그날의 침공이 와 있으면 그쪽이 먼저다.
 * - 판의 숫자는 맞서기를 누른 순간 굳힌다 (fight_json). 끝내기가 오면 두드린 수(사람이 낼 수 있는 만큼으로 깎는다)로 결과를 정한다. 운은 없다.
 * - 맞서기를 누르고 끝내지 않은 판: 다시 맞서기를 누르면 같은 판이 이어지고, fightGraceSeconds 가 지나도록 끝내지 않으면 한 번도 안 두드린 것으로 결판낸다
 *   (질 것 같을 때 나가서 피할 수 없게. 이어 주는 틈은 끊긴 연결을 위한 것).
 * - 앱을 꺼 둔 사이 시각이 지난 침공은 기다린다: 다음에 들어왔을 때 와 있다 (2026-12-04 주인과 정함. 연타가 있어야 하는 전투라서).
 * - 끄적이가 바뀌면(다시 시작 · 떠난 뒤 새 알) 그 끄적이의 기록으로 새로 시작한다. 별 · 패시브 · 퀘스트 기록은 남는다.
 * - 알 · 스타팅이 아닌 끄적이 · 떠난 끄적이에게는 침공이 없다 (INVASION_NOT_READY). 침공 시계는 알에서 깨어난 뒤부터 돈다.
 * 한 사람의 일은 침공 줄(invasion_state)을 잠그고 차례로 한다. tamagotchi.invasion.enabled 가 켜져 있을 때만 만들어진다.
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "tamagotchi.invasion.enabled", havingValue = "true")
public class InvasionService {

    /** 사장의 그림 자리 (앱이 부서 id 처럼 받아 그림을 고른다) */
    static final String BOSS_ART = "boss";

    static final ObjectMapper JSON = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    /** 기술 싸움의 판(JSON 글)이 가질 수 있는 길이 */
    static final int MAX_RUN = 6000;
    private static final BattleSkill PLAIN_SKILL = new BattleSkill("slash", "한 방", List.of("#ff9f1c", "#3a2a20", "#fff3d6"), "spark");

    private final InvasionStateRepository states;
    private final TamagotchiRepository pets;
    private final TamagotchiService tamagotchiService;
    private final PointService points;
    private final OwnDoodleRepository ownDoodles;
    private final InvasionRules rules;
    private volatile Clock clock;   // 테스트만 useClock 으로 바꾼다
    private final TransactionTemplate tx;
    private volatile int intervalSeconds;   // 0 이면 규칙 표의 하루 한 번. 테스트만 useInterval 로 바꾼다
    private final boolean rushEnabled;

    public InvasionService(InvasionStateRepository states, TamagotchiRepository pets, TamagotchiService tamagotchiService, PointService points,
                           OwnDoodleRepository ownDoodles, InvasionRules rules, Clock clock, PlatformTransactionManager txManager,
                           @Value("${tamagotchi.invasion.interval-seconds:0}") int intervalSeconds,
                           @Value("${tamagotchi.invasion.rush-enabled:false}") boolean rushEnabled) {
        this.states = states;
        this.pets = pets;
        this.tamagotchiService = tamagotchiService;
        this.points = points;
        this.ownDoodles = ownDoodles;
        this.rules = rules;
        this.clock = clock;
        this.tx = new TransactionTemplate(txManager);
        this.intervalSeconds = Math.max(0, intervalSeconds);
        this.rushEnabled = rushEnabled;
    }

    /** 테스트가 시계를 바꿔 끼운다 */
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

    // ── 하는 일 ──

    public Home home(User user) {
        return locked(user, (s, pet, now) -> view(s, pet, now, 0));
    }

    public Fight fight(User user) {
        return fight(user, false);
    }

    /**
     * 침공이 와서 맞서기를 눌렀다: 판을 굳히고 그 숫자를 준다. 끝내지 않은 판이 있으면 그 판을 다시 준다.
     * bonus: 덤 침공에 맞선다 (와 있을 때만. 악당의 세기는 그날의 침공과 같다)
     */
    public Fight fight(User user, boolean bonus) {
        return fight(user, bonus, false);
    }

    /** manual: 기술 싸움으로 맞선다 (앱이 차례마다 고르고 night 로 끝을 알린다. 끝내지 않은 판을 더 오래 기다려 준다) */
    public Fight fight(User user, boolean bonus, boolean manual) {
        return fight(user, bonus, manual, false);
    }

    /**
     * early: 먼저 맞서기 (2026-12-22 주인). 침공 시각을 기다리지 않고 다음 악당을 지금 불러 싸운다 (기술 싸움만).
     * 지면 여느 침공처럼 잡혀가고, 지켜 내면 직급이 오른다. 그날 저녁의 침공은 그대로 온다 (보상을 고른 뒤 다음 시각이 다시 잡힌다).
     * 콘솔 기록으로 14일 동안 침공에 맞선 것이 네 번뿐이었다: 첫날 들어온 사람도 바로 한 판을 할 수 있게 한다. 체력 · SP 가 이어지니 몇 판을 이어 갈지는 맞서는 사람이 정한다
     */
    public Fight fight(User user, boolean bonus, boolean manual, boolean early) {
        return locked(user, (s, pet, now) -> {
            if (!InvasionState.WAIT.equals(s.getPhase())) throw new CodedException("INVASION_NOT_DUE", "지금은 맞설 침공이 없어요.");
            if (s.isFighting()) {
                if (manual) s.manualFight();
                return fightView(s, pet, read(s.getFightJson()));
            }
            boolean called = early && manual && !bonus;
            if (bonus ? !bonusDue(s, now) : !called && now.isBefore(s.getNextAt())) throw new CodedException("INVASION_NOT_DUE", "아직 침공이 오지 않았어요.");
            InvasionRules.Dept dept = bonus ? rules.bonusDept(s.getUserId(), now.toLocalDate()) : rules.dept(s.getUserId(), s.getRuns(), s.getWins());
            InvasionRules.Fight f = rules.fight(dept, stageOf(pet), s.getWins(), s.cardList(), s.passiveLevels(),
                    pet.digested(), pet.sick(now).ill());
            s.openFight(write(f), bonus ? InvasionState.BONUS : InvasionState.DAILY, now);
            if (manual) s.manualFight();
            if (called && now.isBefore(s.getNextAt())) log.info("침공 먼저 맞서기 - user={}, 원래 시각 {}", s.getUserId(), s.getNextAt());
            log.info("침공 맞서기 - user={}, {} {} · 내 {}{} 대 악당 {} · 카드 {}장", s.getUserId(), f.deptId(), rules.rank(s.getWins()), f.myBase(), f.sick() ? "(아픔, 원래 " + f.fullBase() + ")" : "", f.foeBase(), f.cards().size());
            return fightView(s, pet, f);
        });
    }

    /** 응원 시간이 끝났다: 두드린 수로 결과를 정한다. 열린 판이 없으면 지금 상태만 돌려준다 */
    public Home finish(User user, int taps) {
        return finish(user, taps, null);
    }

    /** burstAt: 내 카드가 터진 때 (응원 시간이 시작된 뒤의 ms, 터진 차례대로. 없어도 된다: 역전 카드가 밀릴 때의 숫자를 못 받을 뿐이다) */
    public Home finish(User user, int taps, List<Integer> burstAt) {
        return finish(user, taps, burstAt, null);
    }

    /** tapsByAct: 세 합으로 나눈 판을 본 앱이 알리는 합마다의 연타 수 (있으면 이것으로 결과를 정한다. 예전 앱은 보내지 않는다) */
    public Home finish(User user, int taps, List<Integer> burstAt, List<Integer> tapsByAct) {
        return locked(user, (s, pet, now) -> {
            ResultView result = s.isFighting() ? settle(s, pet, taps, burstAt, tapsByAct, now) : null;
            return view(s, pet, now, result == null ? 0 : result.ink(), result);
        });
    }

    /**
     * 기술 싸움이 끝났다: 이겼나와 싸움 뒤의 판(줄어든 체력 · SP)을 받는다. 판은 앱이 굴린다 (혼자 하는 싸움이라 결과를 믿는다).
     * 그날의 침공: 이기면 보상을 고를 차례(PICK), 지면 잡혀간다. 사장을 처음 이긴 스타팅은 쓰러진다. 덤 침공: 이기면 잉크, 져도 잡혀가지 않는다.
     * 열린 판이 없으면 지금 상태만 돌려준다 (같은 요청이 두 번 와도 한 번만 결판난다)
     */
    public Home night(User user, boolean won, String run) {
        String json = cleanRun(run);
        return locked(user, (s, pet, now) -> {
            ResultView result = s.isFighting() ? settleManual(s, pet, won, json, now) : null;
            return view(s, pet, now, result == null ? 0 : result.ink(), result);
        });
    }

    /** 기술 싸움에서 지켜 낸 뒤 보상을 골랐다: 보상이 든 판을 적고 다시 기다린다. 고를 차례가 아니면 지금 상태만 돌려준다 */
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

    /** 기술 싸움의 판을 적어 둔다 (홈에서 돌봐 돌아온 체력 · SP, 고른 갈래). 맞서는 중 · 잡혀간 뒤에는 적지 않는다 */
    public Home saveRun(User user, String run) {
        String json = cleanRun(run);
        return locked(user, (s, pet, now) -> {
            if (json != null && !s.isFighting() && InvasionState.WAIT.equals(s.getPhase())) s.saveSkillRun(json, now);
            return view(s, pet, now, 0);
        });
    }

    /** 와 있는 덤 침공을 맞서지 않고 보낸다 */
    public Home skipBonus(User user) {
        return locked(user, (s, pet, now) -> {
            if (!s.isFighting()) s.clearBonus(now);
            return view(s, pet, now, 0);
        });
    }

    /** 알림을 봤다: 지운다 (없으면 지금 상태만 돌려준다) */
    public Home ackNotice(User user) {
        return locked(user, (s, pet, now) -> {
            s.clearNotice(now);
            return view(s, pet, now, 0);
        });
    }

    /** 광고를 본 뒤: 이번 침공을 미룬다 (침공이 가까워졌을 때부터, 한 침공에 한 번). 미룰 수 없으면 지금 상태만 돌려준다 */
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

    /** 지켜 낸 뒤: 내놓은 카드 가운데 한 장을 갖는다 */
    public Home pick(User user, String card) {
        return locked(user, (s, pet, now) -> {
            if (InvasionState.PICK.equals(s.getPhase()) && card != null && s.offerList().contains(card)) {
                if (s.isOfferBonus()) s.pickedBonus(card, rules.maxCards(), now);
                else s.picked(card, rules.maxCards(), nextAfter(now), now);
            }
            return view(s, pet, now, 0);
        });
    }

    /**
     * 되사 올 수 있나: 나만의 끄적이는 어느 단계든 (그 아이를 되찾는 값), 스타팅은 스케치 · 완성작까지 키웠을 때만 (스타팅은 그냥 다시 고를 수 있으니 진화 할인이 있을 때만 값어치가 있다)
     */
    private static boolean buyable(Tamagotchi pet) {
        if (pet.isOwnDoodle()) return true;
        return pet.getEvolutionStage() == EvolutionStage.CHILD || pet.getEvolutionStage() == EvolutionStage.ADULT;
    }

    /** 잡혀간 끄적이를 되사 오는 값. 잡혀가지 않았거나 되사 올 것이 없으면 null */
    public BuyBackPrice buyBackPrice(User user) {
        return locked(user, (s, pet, now) -> InvasionState.CAPTURED.equals(s.getPhase()) && buyable(pet) ? BuyBackPrice.of(pet.getEvolutionStage()) : null);
    }

    /**
     * 잡혀간 끄적이를 영업부에서 되사 온다 (2026-12-17): 붉은 잉크나 검은 잉크로 값을 내면 그 아이가 낙서부터 다시 시작하고(restart 와 같다: 새 알 · 응원카드 · 지켜 낸 횟수 처음부터),
     * 잡혀갈 때 닿았던 단계까지의 진화 값이 싸진다 (Tamagotchi.cheapEvolveUpTo). pay: red | black.
     * 거절: INVASION_NOT_CAPTURED · NOT_ENOUGH_RED_INK · NOT_ENOUGH_INK · OWN_DOODLE_NOT_FOUND
     */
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
            // 같은 잡혀감에 값을 두 번 받지 않게: 끄적이와 싸운 판 수로 요청 번호를 만든다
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

    /**
     * 잡혀간 뒤 다시 시작: 지금 끄적이는 새 알이 되고(TamagotchiService.reset) 그 알을 고른 끄적이로 정한다.
     * starterId: 스타팅 id, 또는 own:&lt;보관함 id&gt; (값을 내고 그려 둔 나만의 끄적이: 그림은 보관함에 그대로 있어 값이 다시 들지 않는다).
     * 응원카드 · 지켜 낸 횟수는 처음으로 돌아가고, 별 · 패시브 · 퀘스트 기록은 남는다. 침공 시계는 알에서 깨어난 뒤부터 다시 돈다
     */
    public Home restart(User user, String starterId) {
        String ownId = InvasionState.ownIdOf(starterId);
        if (ownId == null && !StarterCatalog.has(starterId)) throw new IllegalArgumentException("모르는 스타팅 끄적이예요.");
        return locked(user, (s, pet, now) -> {
            boolean fallen = InvasionState.FALLEN.equals(s.getPhase());
            if (!InvasionState.CAPTURED.equals(s.getPhase()) && !fallen) throw new CodedException("INVASION_NOT_CAPTURED", "잡혀갔을 때만 다시 시작할 수 있어요.");
            // 쓰러진 스타팅이 남긴 알에서는 내가 그린 끄적이만 태어난다 (2026-12-11 주인: "그림 완성을 해야 진행이 되겠다")
            if (fallen && ownId == null) throw new CodedException("INVASION_DRAW_FIRST", "알 속 아이를 먼저 그려 주세요.");
            OwnDoodle own = null;
            if (ownId != null) {
                // 새 알로 돌리기 전에 본다: 남의 것 · 아직 그리는 중이면 지금 끄적이를 건드리지 않고 거절한다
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

    /**
     * 하루 이야기에서 주워 온 응원카드 한 장을 넣는다 (AwayService). 넣었으면 true.
     * 가방이 꽉 찼으면 가장 약한 카드(세기가 가장 작은 것, 같으면 오래된 것)와 바꾼다: 주워 온 카드가 그보다 세지 않으면 넣지 않는다
     * (주워 온 카드가 아껴 고른 카드를 밀어내 오히려 약해지지 않게). 이미 가진 카드 · 모르는 카드도 false
     */
    public boolean gift(User user, String card) {
        if (card == null || !rules.knows(card)) return false;
        return locked(user, (s, pet, now) -> {
            List<String> mine = s.cardList();
            if (mine.size() < rules.maxCards()) return s.gift(card, null, now);
            String weakest = rules.weakest(mine);
            return rules.strength(card) > rules.strength(weakest) && s.gift(card, weakest, now);
        });
    }

    /** 패시브 한 단계 배우기. 배울 수 없으면(별 모자람 · 잠김 · 다 배움) 지금 상태만 돌려준다 */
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

    /** 패시브를 모두 되돌린다 (쓴 별이 돌아온다) */
    public Home unlearn(User user) {
        return locked(user, (s, pet, now) -> {
            s.setPassives(Map.of(), s.getStars() + rules.spentStars(s.passiveLevels()), now);
            return view(s, pet, now, 0);
        });
    }

    /** 다 찬 퀘스트의 보상(검은 잉크)을 받는다. 한 번만 */
    public Home claim(User user, String questId) {
        return locked(user, (s, pet, now) -> {
            InvasionRules.Quest quest = rules.quests().stream().filter(q -> q.id().equals(questId)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("모르는 퀘스트예요."));
            if (s.claimedList().contains(quest.id())) throw new IllegalStateException("이미 받은 보상이에요.");
            if (questValue(s, quest) < quest.goal()) throw new IllegalStateException("아직 끝내지 않은 퀘스트예요.");
            s.claim(quest.id(), now);
            // 유저 · 퀘스트마다 고정 키라서 지급 기록(point_transaction)에서도 한 번만 들어간다
            if (quest.ink() > 0) points.earnPoint(user, quest.ink(), "invasion-quest-" + user.getId() + "-" + quest.id());
            log.info("침공 퀘스트 보상 - user={}, quest={}, 잉크 {}", user.getId(), quest.id(), quest.ink());
            return view(s, pet, now, quest.ink());
        });
    }

    /** 개발: 소화한 양 · 파워를 정해 놓는다 (아픈 모습 · 숫자를 바로 보려고. tamagotchi.invasion.rush-enabled 가 켜져 있을 때만). 비운 것은 그대로 둔다 */
    public Home devCondition(User user, Integer digested, Integer strength) {
        if (!rushEnabled) throw new CodedException("INVASION_RUSH_OFF", "쓸 수 없는 기능이에요.");
        return locked(user, (s, pet, now) -> {
            pet.devCondition(digested, strength, now);
            return view(s, pet, now, 0);
        });
    }

    /** 개발: 기다리지 않고 바로 침공 (tamagotchi.invasion.rush-enabled 가 켜져 있을 때만) */
    public Home rush(User user) {
        return rush(user, false);
    }

    /** bonus: 그날의 침공 대신 덤 침공을 지금 오게 한다 */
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

    // ── 속 ──

    /** 침공 줄을 잠그고 일한다. 먼저 끄적이가 침공을 받을 수 있는지 보고, 줄을 지금 끄적이에 맞춘다 */
    private <T> T locked(User user, Work<T> work) {
        Long userId = user.getId();
        ready(pets.findActiveByUserId(userId).orElse(null)); // 침공이 없는 사람에게는 줄도 만들지 않는다
        if (!states.existsByUserId(userId)) {
            try {
                tx.executeWithoutResult(st -> states.saveAndFlush(InvasionState.blank(userId, LocalDateTime.now(clock))));
            } catch (DataIntegrityViolationException e) {
                // 같은 사람의 요청이 겹쳐 다른 쪽이 먼저 만들었다: 그 줄을 쓴다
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
        // 그림이 다 있는 끄적이(스타팅 · 값을 내고 그린 나만의 끄적이)만 침공을 받는다
        if (pet == null || !pet.isReadyMade() || pet.isDead() || pet.getEvolutionStage() == EvolutionStage.EGG) {
            throw new CodedException("INVASION_NOT_READY", "아직 침공이 오지 않아요.");
        }
        return pet;
    }

    /** 줄을 지금 끄적이에 맞춘다: 끄적이가 바뀌었으면 새로 시작하고, 시계가 안 돌고 있었으면 돌리고, 너무 오래 열려 있던 판은 결판낸다 */
    private void sync(InvasionState s, Tamagotchi pet, LocalDateTime now) {
        Map<String, Integer> levels = s.passiveLevels();
        if (!pet.getPublicId().equals(s.getPetPublicId())) {
            boolean had = s.getPetPublicId() != null;   // 침공을 받던 사람의 끄적이가 바뀌었다 (처음 받는 사람이 아니다)
            s.startRun(pet.getPublicId(), keyOf(pet), rules.firstCards(levels), nextAfter(now), now);
            // 응원카드 · 지켜 낸 횟수가 처음으로 돌아가고 침공 시각도 다시 잡힌다: 와 있던 침공이 말없이 사라진 것처럼 보이지 않게 알린다
            if (had) s.note(InvasionState.NOTICE_NEW_PET, now);
        }
        if (s.getNextAt() == null) s.schedule(nextAfter(now), now);
        boolean manual = s.isManualFight();
        if (s.isFighting() && s.getFightStartedAt().plusSeconds(manual ? rules.manualGraceSeconds() : rules.fightGraceSeconds()).isBefore(now)) {
            log.info("침공 판을 끝내지 않고 나갔다 - user={}: {}", s.getUserId(), manual ? "기술 싸움을 두고 나갔다, 진 것으로 결판" : "한 번도 안 두드린 것으로 결판");
            boolean bonus = s.isBonusFight();
            ResultView r = manual ? settleManual(s, pet, false, null, now) : settle(s, pet, 0, null, null, now);
            s.note(InvasionState.leftNotice(bonus, r.won()), now);   // 결과 화면을 못 봤으니 다음에 들어왔을 때 알린다
        }
        // 덤 침공은 날마다 한 번 굴린다 (어제 것은 사라진다). 맞서는 중인 판은 건드리지 않는다
        LocalDate today = now.toLocalDate();
        if (!today.equals(s.getBonusDay()) && !s.isFighting()) s.rollBonus(today, rules.bonusAt(s.getUserId(), today, levels), now);
    }

    /** 이 끄적이를 앱이 부르는 이름: 스타팅 id, 또는 own:&lt;보관함 id&gt; */
    private static String keyOf(Tamagotchi pet) {
        return pet.isStarter() ? pet.getStarterId() : InvasionState.OWN + pet.getOwnDoodleId();
    }

    private LocalDateTime nextAfter(LocalDateTime now) {
        return rules.nextInvasion(now, intervalSeconds);
    }

    /** 덤 침공이 와 있다: 기다리는 중이고, 오늘 것이고, 그 시각이 지났다 */
    private boolean bonusDue(InvasionState s, LocalDateTime now) {
        return InvasionState.WAIT.equals(s.getPhase()) && s.getBonusAt() != null && now.toLocalDate().equals(s.getBonusDay()) && !now.isBefore(s.getBonusAt());
    }

    private boolean canPostpone(InvasionState s, LocalDateTime now) {
        return InvasionState.WAIT.equals(s.getPhase()) && !s.isFighting() && !s.isPostponed() && s.getNextAt() != null
                && !s.getNextAt().isAfter(now.plusSeconds(rules.soonSeconds()));
    }

    /** 열린 판을 끝낸다: 두드린 수를 사람이 낼 수 있는 만큼으로 깎아 결과를 정한다 */
    private ResultView settle(InvasionState s, Tamagotchi pet, int taps, List<Integer> burstAt, List<Integer> tapsByAct, LocalDateTime now) {
        InvasionRules.Fight f = read(s.getFightJson());
        long elapsed = Duration.between(s.getFightStartedAt(), now).toMillis();
        // 세 합으로 나눈 판을 본 앱은 합마다의 연타 수를 보낸다. 예전 앱 · 합이 없는 예전 판은 한 번에 두드린 수로 정한다
        InvasionRules.Result r = f.acts() != null && !f.acts().isEmpty() && tapsByAct != null
                ? InvasionRules.actsResult(f, rules.capActTaps(f, tapsByAct, elapsed))
                : rules.result(f, Math.max(0, Math.min(rules.tapCap(f, elapsed), taps)), burstAt);
        Map<String, Integer> levels = s.passiveLevels();
        long seed = s.getUserId() * 1_000_003L + s.getRuns() * 10_007L + s.getWins() * 101L + s.getFights() + 7701;
        if (s.isBonusFight()) {
            // 덤 침공: 져도 잡혀가지 않는다. 이기면 잉크, 때때로 높은 등급 카드
            List<String> offer = r.won() ? rules.bonusOffer(seed, s.getStarterId(), s.cardList(), levels) : List.of();
            int ink = r.won() ? rules.bonusInk() : 0;
            LocalDate day = s.getBonusDay();
            s.bonusDone(offer, now);
            // 유저 · 날마다 고정 키라서 지급 기록에서도 한 번만 들어간다
            if (ink > 0 && pet.getUser() != null) points.earnPoint(pet.getUser(), ink, "invasion-bonus-" + s.getUserId() + "-" + day);
            log.info("덤 침공 결과 - user={}, 연타 {} · {} 대 {} · {}{}", s.getUserId(), taps, r.myPow(), r.foePow(), r.won() ? "이김 · 잉크 " + ink : "짐", offer.isEmpty() ? "" : " · 카드 고르기");
            return new ResultView("bonus", r.won(), ink, !offer.isEmpty());
        }
        if (r.won() && rules.isBoss(s.getWins()) && pet.isStarter() && !s.isBossBeaten()) {
            // 1부의 끝: 사장을 처음 이긴 스타팅은 상처로 쓰러진다 (주인: "처절하게 싸우게 되어서 상처를 많이 입어서 이제 죽게 되고 거기에 알이 남은 거야")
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

    /** 열린 기술 싸움을 끝낸다: 결과는 앱이 알린 대로다. run 은 싸움 뒤의 판 (없으면 그대로 둔다) */
    private ResultView settleManual(InvasionState s, Tamagotchi pet, boolean won, String run, LocalDateTime now) {
        Map<String, Integer> levels = s.passiveLevels();
        int stage = stageOf(pet);
        if (s.isBonusFight()) {
            int ink = won ? rules.bonusInk() : 0;
            // 지급 키는 판마다 다르게 (끄적이 · 그 끄적이로 치른 판 수): 날짜로 묶으면 같은 날 두 번째 판의 지급이 거절되고, 그 예외가 결판까지 되돌려 판이 열린 채 남는다
            String payKey = "invasion-bonus-" + s.getUserId() + "-" + s.getPetPublicId() + "-" + s.getFights();
            s.bonusDone(List.of(), now);
            if (run != null) s.saveSkillRun(run, now);
            if (ink > 0 && pet.getUser() != null) points.earnPoint(pet.getUser(), ink, payKey);
            log.info("덤 침공 결과(기술 싸움) - user={}, {}", s.getUserId(), won ? "이김 · 잉크 " + ink : "짐");
            return new ResultView("bonus", won, ink, false);
        }
        // 지켜 내면 검은 잉크 (직급마다. 지급 키는 판마다 다르다: 끄적이 · 그 끄적이로 치른 판 수)
        int ink = won ? rules.winInk(s.getWins()) : 0;
        String payKey = "invasion-win-" + s.getUserId() + "-" + s.getPetPublicId() + "-" + s.getFights();
        if (won && rules.isBoss(s.getWins()) && pet.isStarter() && !s.isBossBeaten()) {
            s.fallen(rules.stars(s.getWins(), stage, levels), now);
            if (ink > 0 && pet.getUser() != null) points.earnPoint(pet.getUser(), ink, payKey);
            log.info("침공 결과(기술 싸움) - user={}, 사장을 이겼다 · 스타팅이 쓰러짐 · 잉크 {}", s.getUserId(), ink);
            return new ResultView("boss", true, ink, false);
        }
        if (won) {
            s.defended(List.of(), stage, false, now);
            if (run != null) s.saveSkillRun(run, now);
            if (ink > 0 && pet.getUser() != null) points.earnPoint(pet.getUser(), ink, payKey);
        } else {
            s.captured(rules.stars(s.getWins(), stage, levels), now);
        }
        log.info("침공 결과(기술 싸움) - user={}, {} {} · {}", s.getUserId(), rules.rank(s.getWins()), stage, won ? "지켜 냄 · 잉크 " + ink : "잡혀감");
        return new ResultView("daily", won, ink, won);
    }

    /** 앱이 보낸 판: JSON 객체여야 하고 너무 크면 안 된다. 비어 있으면 null (적지 않는다) */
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
        // 스타팅은 정해 둔 기술. 나만의 끄적이는 스파링에서 정해 둔 지금 단계 기술이 있으면 그것을, 없으면 기본 기술을 쓴다 (여기서 AI 를 부르지 않는다)
        BattleSkill mine = StarterCatalog.skill(s.getStarterId(), stage)
                .or(() -> pet.getEvolutionStage() == stage ? BattleSkillService.current(pet) : java.util.Optional.empty())
                .orElse(PLAIN_SKILL);
        // 사장은 제 그림으로 선다 (앱의 assets/villains/boss). 카드 · 기술은 그날 차례의 부서 것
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
        Map<String, Integer> levels = s.passiveLevels();
        InvasionRules.Dept dept = rules.dept(s.getUserId(), s.getRuns(), s.getWins());
        // 알(다시 시작한 직후)이면 시계가 아직 돌지 않는다: 깨어난 뒤에 올 시각을 어림해 보여 준다
        LocalDateTime next = s.getNextAt() != null ? s.getNextAt() : nextAfter(now);
        // 덤 침공: 오늘 것이 남아 있을 때만 알린다 (맞서는 중이면 그 판이 끝난 뒤에)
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
                Math.max(0, rules.bossAt() - s.getWins()), s.getSkillRun(), rules.winInk(s.getWins()));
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
