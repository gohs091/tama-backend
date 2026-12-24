package com.tamagochi.tamagochi.service.tamagotchi;

import com.tamagochi.tamagochi.domain.tamagotchi.BattleRules;
import com.tamagochi.tamagochi.domain.tamagotchi.DebuffRules;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.promotion.PromotionOutcome;
import com.tamagochi.tamagochi.domain.spar.SparDrop;
import com.tamagochi.tamagochi.domain.tamagotchi.TrainBlock;
import com.tamagochi.tamagochi.domain.tamagotchi.TrainingResult;
import com.tamagochi.tamagochi.domain.tamagotchi.TrainingSession;
import com.tamagochi.tamagochi.service.promotion.PromotionService;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.point.PointService;
import com.tamagochi.tamagochi.service.spar.SparDropService;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
@Slf4j
public class TamagotchiService {
    private static final int ITEM_COST = 5;
    private static final int MAX_TRAINING_CLICKS = 60;

    private final TamagotchiRepository tamagotchiRepository;
    private final PointService pointService;
    private final TrainingSessionService trainingSessionService;
    private final SparDropService sparDropService;
    private final PromotionService promotionService;
    private final com.tamagochi.tamagochi.service.membership.PainterMembershipService membershipService;
    private final com.tamagochi.tamagochi.service.farm.FarmService farmService;
    private final com.tamagochi.tamagochi.service.tower.ExpeditionGuard expeditionGuard;
    private final com.tamagochi.tamagochi.service.quest.StarterQuestService starterQuestService;
    private final com.tamagochi.tamagochi.service.usage.UsageRecorder usageRecorder;
    private final PetFormRecorder petFormRecorder;
    private final PetGrowRecorder petGrowRecorder;
    private final java.time.Clock clock;
    private final com.tamagochi.tamagochi.service.economy.DailyPlayService dailyPlayService;
    private final com.tamagochi.tamagochi.domain.economy.EconomyRules economyRules;
    private final EvolutionInk evolutionInk;

    @Transactional
    public Tamagotchi recover(User user, String idempotencyKey) {
        Tamagotchi tamagotchi = tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));
        if (tamagotchi.isDead()) throw new IllegalStateException("다마고치가 죽었어요.");
        requireHome(tamagotchi);
        if (tamagotchi.getEvolutionStage() == EvolutionStage.EGG) throw new IllegalStateException("알 상태에서는 회복할 수 없어요.");
        Tamagotchi.Recovery plan = tamagotchi.planRecovery();
        if (plan.items() == 0) throw new IllegalStateException("포만감과 파워가 이미 가득 찼어요.");
        if (plan.meats() > 0) expeditionGuard.requireHomeToFeed(user);
        dailyPlayService.addCares(user.getId(), plan.items());
        pointService.usePoint(user, plan.items() * ITEM_COST, idempotencyKey);
        java.time.LocalDateTime starveBefore = tamagotchi.getHungryStartedAt(), exhaustBefore = tamagotchi.getStrengthEmptySince();
        tamagotchi.recover(plan);
        petGrowRecorder.cared(user.getId(), tamagotchi, plan.meats(), plan.pills(), starveBefore, exhaustBefore);
        farmService.progress(user, com.tamagochi.tamagochi.domain.farm.FarmCatalog.Quest.MEAT, plan.meats());
        farmService.progress(user, com.tamagochi.tamagochi.domain.farm.FarmCatalog.Quest.PILL, plan.pills());
        starterQuestService.markDone(user, com.tamagochi.tamagochi.domain.quest.StarterQuest.CARE);
        log.info("한 판만큼 회복 - user={}, 고기 {} · 알약 {}, 잉크 {}", user.getId(), plan.meats(), plan.pills(), plan.items() * ITEM_COST);
        return tamagotchi;
    }

    @Transactional
    public void feed(User user, String idempotencyKey) {

        Tamagotchi tamagotchi = tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));

        if (tamagotchi.isDead()) {
            throw new IllegalStateException("다마고치가 죽었어요.");
        }
        requireHome(tamagotchi);
        expeditionGuard.requireHomeToFeed(user);
        if (tamagotchi.isFull()) {
            throw new IllegalStateException("배가 불러서 더 먹을 수 없어요.");
        }

        dailyPlayService.addCares(user.getId(), 1);

        pointService.usePoint(user, ITEM_COST, idempotencyKey);

        java.time.LocalDateTime starveBefore = tamagotchi.getHungryStartedAt();
        tamagotchi.feed();
        petGrowRecorder.cared(user.getId(), tamagotchi, 1, 0, starveBefore, null);
        farmService.progress(user, com.tamagochi.tamagochi.domain.farm.FarmCatalog.Quest.MEAT, 1);
        starterQuestService.markDone(user, com.tamagochi.tamagochi.domain.quest.StarterQuest.CARE);
    }

    @Transactional
    public void hatch(User user, String idempotencyKey, boolean paysRedInk) {
        Tamagotchi tamagotchi = tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));

        if (tamagotchi.getEvolutionStage() != EvolutionStage.EGG) {
            throw new IllegalStateException("알 상태가 아닙니다.");
        }
        if (tamagotchi.isDead()) {
            throw new IllegalStateException("다마고치가 죽었어요.");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        tamagotchi.markLegacyEggIfMissing(now);
        boolean waitedFree = tamagotchi.hatchFreeByWait(now);
        if (paysRedInk && !com.tamagochi.tamagochi.domain.auth.StoreUsers.is(user) && !tamagotchi.hatchFree(now)) {
            pointService.useRedInk(user, Tamagotchi.HATCH_RED_INK, "hatch-" + tamagotchi.getPublicId());
        }
        tamagotchi.hatch();
        usageRecorder.petEvent(user.getId(), tamagotchi.getPublicId(), com.tamagochi.tamagochi.domain.usage.PetEventType.HATCH, tamagotchi.getEvolutionStage(), null);
        petFormRecorder.record(user.getId(), tamagotchi);
        log.info("부화 - tamagotchi: {}{}", tamagotchi.getName(), waitedFree ? " (알이 된 지 오래돼 붉은 잉크 없이)" : "");
    }

    @Transactional
    public Tamagotchi evolve(User user) {
        Tamagotchi tamagotchi = tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));
        EvolutionStage from = tamagotchi.getEvolutionStage();
        EvolutionStage next = com.tamagochi.tamagochi.domain.tamagotchi.EvolutionRules.next(from);
        if (tamagotchi.isInEvolutionZone() && next != null) evolutionInk.pay(user, tamagotchi, next);
        tamagotchi.evolveIfReady();
        evolutionInk.grown(tamagotchi);
        usageRecorder.stageChanged(user.getId(), tamagotchi, from);
        petFormRecorder.record(user.getId(), tamagotchi);
        log.info("진화! {} -> {}", from, tamagotchi.getEvolutionStage());
        return tamagotchi;
    }

    @Transactional
    public Tamagotchi reset(User user) {
        Tamagotchi existing = tamagotchiRepository.findActiveByUserId(user.getId()).orElse(null);
        expeditionGuard.requireHomeToRestart(user, existing == null || existing.isDead());
        if (existing == null) {
            return create(user, "끄적이", null);
        }
        String oldPublicId = existing.getPublicId();
        EvolutionStage oldStage = existing.getEvolutionStage();
        existing.reset(LocalDateTime.now(clock));
        usageRecorder.petEvent(user.getId(), oldPublicId, com.tamagochi.tamagochi.domain.usage.PetEventType.RESTART, oldStage, null);
        return existing;
    }

    @Transactional
    public Tamagotchi soothe(User user) {
        Tamagotchi pet = tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));
        if (!pet.isDead()) throw new com.tamagochi.tamagochi.exception.CodedException("NOT_SULKING", "삐진 끄적이가 없어요.");
        pet.soothe(java.time.LocalDate.now(clock));
        return pet;
    }

    @Transactional
    public Tamagotchi comeBack(User user, boolean ad) {
        Tamagotchi pet = tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));
        if (!pet.isDead()) throw new com.tamagochi.tamagochi.exception.CodedException("NOT_SULKING", "삐진 끄적이가 없어요.");
        if (!ad && !pet.soothed()) throw new com.tamagochi.tamagochi.exception.CodedException("NOT_SOOTHED", "아직 덜 달랬어요.");
        pet.comeBack(LocalDateTime.now(clock));
        usageRecorder.petEvent(user.getId(), pet.getPublicId(), com.tamagochi.tamagochi.domain.usage.PetEventType.RETURN, pet.getEvolutionStage(), ad ? "ad" : "days");
        log.info("삐진 끄적이가 돌아옴 - user={}, pet={}, {}", user.getId(), pet.getPublicId(), ad ? "광고" : "사흘");
        return pet;
    }

    @Transactional
    public Tamagotchi rename(User user, String rawName) {
        String name = PetNameRules.clean(rawName);
        Tamagotchi tamagotchi = tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));
        tamagotchi.rename(name);
        log.info("끄적이 이름 - user={}, pet={}", user.getId(), tamagotchi.getPublicId());
        return tamagotchi;
    }

    @Transactional
    public Tamagotchi adoptStarter(User user, String starterId) {
        Tamagotchi tamagotchi = tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));
        tamagotchi.adoptStarter(starterId);
        tamagotchi.hatch();
        usageRecorder.petEvent(user.getId(), tamagotchi.getPublicId(), com.tamagochi.tamagochi.domain.usage.PetEventType.HATCH, tamagotchi.getEvolutionStage(), null);
        petFormRecorder.record(user.getId(), tamagotchi);
        log.info("스타팅 끄적이 - tamagotchi: {}, starter: {} (바로 낙서)", tamagotchi.getPublicId(), starterId);
        return tamagotchi;
    }

    @Transactional
    public Tamagotchi create(User user, String name, String faction) {
        Tamagotchi tamagotchi = Tamagotchi.builder()
                .user(user)
                .name(name == null || name.isBlank() ? Tamagotchi.DEFAULT_NAME : PetNameRules.clean(name))
                .faction(faction)
                .evolutionStage(EvolutionStage.EGG)
                .eggSince(LocalDateTime.now(clock))
                .hunger(Tamagotchi.INITIAL_HUNGER)
                .strength(Tamagotchi.INITIAL_STRENGTH)
                .feedCount(0)
                .sleepyStartHour(Tamagotchi.randomSleepyStartHour())
                .build();

        return tamagotchiRepository.save(tamagotchi);
    }

    @Transactional
    public Tamagotchi forceEvolve(User user) {
        Tamagotchi tamagotchi = tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));

        EvolutionStage next = switch (tamagotchi.getEvolutionStage()) {
            case EGG   -> EvolutionStage.BABY;
            case BABY  -> EvolutionStage.CHILD;
            case CHILD -> EvolutionStage.ADULT;
            case ADULT -> throw new IllegalStateException("이미 완성작입니다.");
        };

        EvolutionStage from = tamagotchi.getEvolutionStage();
        tamagotchi.evolve(next);
        evolutionInk.grown(tamagotchi);
        usageRecorder.stageChanged(user.getId(), tamagotchi, from);
        petFormRecorder.record(user.getId(), tamagotchi);
        log.info("[TEST] 강제 진화: {} -> {}", tamagotchi.getEvolutionStage(), next);
        return tamagotchi;
    }

    @Transactional
    public void saveImage(User user, String stage, String imageBase64) {
        Tamagotchi tamagotchi = tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));
        tamagotchi.saveStageImage(stage, imageBase64);
    }

    @Transactional()
    public Tamagotchi getByUserId(Long userId) {
        Tamagotchi tamagotchi = tamagotchiRepository.findActiveByUserId(userId)
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));
        tamagotchi.markLegacyEggIfMissing(LocalDateTime.now(clock));
        return tamagotchi;
    }
    @Transactional
    public void sleep(User user) {
        Tamagotchi tamagotchi = tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));

        if (tamagotchi.isDead()) {
            throw new IllegalStateException("다마고치가 죽었어요.");
        }
        requireHome(tamagotchi);

        tamagotchi.sleep(LocalDateTime.now());
        starterQuestService.markDone(user, com.tamagochi.tamagochi.domain.quest.StarterQuest.SLEEP);
    }

    @Transactional
    public void wakeUp(User user) {
        Tamagotchi tamagotchi = tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));

        tamagotchi.wakeUp();
    }

    @Transactional
    public void clean(User user, String idempotencyKey) {
        Tamagotchi tamagotchi = tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));

        if (tamagotchi.isDead()) {
            throw new IllegalStateException("다마고치가 죽었어요.");
        }
        if (tamagotchi.getPoopCount() == 0) {
            throw new IllegalStateException("치울 똥이 없어요.");
        }

        pointService.usePoint(user, 3, idempotencyKey);

        tamagotchi.cleanPoop();
        starterQuestService.markDone(user, com.tamagochi.tamagochi.domain.quest.StarterQuest.CLEAN);
        log.info("청소 완료 - tamagotchi: {}", tamagotchi.getName());
    }

    @Transactional
    public TrainingSession startTraining(User user, String rematchSessionId) {
        Tamagotchi tamagotchi = tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));
        requireTrainable(tamagotchi);
        TrainingSession session = trainingSessionService.start(user);
        java.util.Optional<TrainingSession> previous = trainingSessionService.findMine(user, rematchSessionId)
                .filter(TrainingSession::hasEnemy);
        if (previous.isPresent()) session.rematch(previous.get());
        else if (!session.hasEnemy()) session.setEnemy(BattleRules.randomEnemy(tamagotchi.level(), tamagotchi.might()));
        return session;
    }

    public int rescueLeft(User user) {
        return economyRules.rescueLeft(dailyPlayService.inlineReady() ? dailyPlayService.today(user.getId()).spars() : 0);
    }

    private void requireHome(Tamagotchi tamagotchi) {
        if (tamagotchi.isBathing()) {
            throw new IllegalStateException("잉크통에 들어가 있어요. 꺼낸 뒤에 해 주세요.");
        }
        if (tamagotchi.isAdventuring()) {
            throw new IllegalStateException("모험을 떠나 있어요. 돌아온 뒤에 해 주세요.");
        }
    }

    private void requireTrainable(Tamagotchi tamagotchi) {
        TrainBlock block = TrainBlock.of(tamagotchi);
        if (block != null) throw new IllegalStateException(block.message());
    }

    @Transactional
    public TrainingResult training(User user, String sessionId, int clickCount, String idempotencyKey, boolean hero) {
        Tamagotchi tamagotchi = tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));

        requireTrainable(tamagotchi);
        EvolutionStage stageBefore = tamagotchi.getEvolutionStage();
        TrainingSession session = trainingSessionService.consume(user, sessionId);

        int taps = Math.min(Math.max(clickCount, 0), MAX_TRAINING_CLICKS);
        if (!session.hasEnemy()) session.setEnemy(BattleRules.randomEnemy(tamagotchi.level(), tamagotchi.might()));
        int condition = tamagotchi.sparCondition();
        double myPower = BattleRules.power(tamagotchi.might(), taps, condition, session.getMyLuck());
        double enemyPower = BattleRules.power(session.getEnemyMight(), session.getEnemyTaps(), session.getEnemyCondition(), session.getEnemyLuck());
        boolean win = myPower > enemyPower;

        int round = 0;
        if ((hero || economyRules.sparLightOn()) && dailyPlayService.inlineReady()) round = dailyPlayService.addSpar(user.getId());
        else dailyPlayService.addSparLater(user.getId());
        int cost = economyRules.sparCost(round);
        tamagotchi.consumeForTraining(cost, cost);
        tamagotchi.addFatigue(Tamagotchi.FATIGUE_TRAINING);
        farmService.progress(user, com.tamagochi.tamagochi.domain.farm.FarmCatalog.Quest.TRAIN, 1);
        starterQuestService.markDone(user, com.tamagochi.tamagochi.domain.quest.StarterQuest.TRAIN);

        int totalReward = hero ? economyRules.rescueInk(round, win) : tapReward(tamagotchi.getEvolutionStage(), taps);
        boolean painter = membershipService.isPainter(user.getId());
        if (painter) totalReward *= 2;

        if (totalReward > 0) pointService.earnPoint(user, totalReward, idempotencyKey + "-earn");

        int mightBefore = tamagotchi.might();
        evolutionInk.gate(user, tamagotchi);
        Tamagotchi.TrainingGain gain = tamagotchi.train(taps, win);
        if (painter) tamagotchi.claimExp();
        evolutionInk.grown(tamagotchi);
        usageRecorder.stageChanged(user.getId(), tamagotchi, stageBefore);
        petFormRecorder.record(user.getId(), tamagotchi);
        petGrowRecorder.trained(user.getId(), tamagotchi);

        PromotionOutcome promotion = tamagotchi.getEvolutionStage() == EvolutionStage.ADULT
                ? promotionService.evaluate(user, session.getId(), taps)
                : null;

        SparDrop drop = sparDropService.roll(user, session.getEnemyKey(), win);

        log.info("트레이닝 완료 - tamagotchi: {}, taps: {}, win: {} ({} vs {}), reward: {}, exp: {}, level: {}",
                tamagotchi.getName(), taps, win, Math.round(myPower), Math.round(enemyPower), totalReward, gain.exp(), tamagotchi.level());

        return TrainingResult.builder()
                .clickCount(clickCount)
                .reward(totalReward)
                .evoGain(tamagotchi.legacyPendingEvoGain())
                .evoGauge(tamagotchi.legacyEvoGauge())
                .win(win)
                .enemyTaps(session.getEnemyTaps())
                .expGain(gain.exp())
                .winBonus(gain.winBonus())
                .pendingExp(tamagotchi.pendingExp())
                .mightGain(tamagotchi.might() - mightBefore)
                .wins(tamagotchi.wins())
                .losses(tamagotchi.losses())
                .level(tamagotchi.level())
                .exp(tamagotchi.exp())
                .expToNext(tamagotchi.expToNext())
                .inEvolutionZone(tamagotchi.isInEvolutionZone())
                .promotion(promotion)
                .drop(drop)
                .cost(economyRules.sparLightRoundsPerDay() > 0 ? cost : null)
                .lightLeft(economyRules.sparLightRoundsPerDay() > 0 ? Math.max(0, economyRules.sparLightRoundsPerDay() - round) : null)
                .rescued(hero ? economyRules.rescue(round) : null)
                .rescueLeft(hero ? economyRules.rescueLeft(round) : null)
                .build();
    }

    private static int tapReward(EvolutionStage stage, int taps) {
        int base = switch (stage) {
            case BABY -> 1;
            case CHILD -> 2;
            case ADULT -> 3;
            default -> 0;
        };
        return base + taps / 5;
    }

    @Transactional
    public Tamagotchi devLevelUp(User user) {
        Tamagotchi tamagotchi = tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));
        EvolutionStage stageBefore = tamagotchi.getEvolutionStage();
        tamagotchi.addExp(tamagotchi.expToNext() - tamagotchi.exp());
        evolutionInk.grown(tamagotchi);
        usageRecorder.stageChanged(user.getId(), tamagotchi, stageBefore);
        petFormRecorder.record(user.getId(), tamagotchi);
        log.info("[TEST] 레벨 업: Lv.{}", tamagotchi.level());
        return tamagotchi;
    }

    @Transactional
    public void eatPill(User user, String idempotencyKey) {
        Tamagotchi tamagotchi = tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));

        if (tamagotchi.isDead()) {
            throw new IllegalStateException("다마고치가 죽었어요.");
        }
        requireHome(tamagotchi);
        if (tamagotchi.getEvolutionStage() == EvolutionStage.EGG) {
            throw new IllegalStateException("알 상태에서는 알약을 먹을 수 없어요.");
        }
        if (tamagotchi.getStrength() >= 100) {
            throw new IllegalStateException("파워가 가득 차서 더 먹을 수 없어요.");
        }

        dailyPlayService.addCares(user.getId(), 1);

        pointService.usePoint(user, ITEM_COST, idempotencyKey);

        java.time.LocalDateTime exhaustBefore = tamagotchi.getStrengthEmptySince();
        tamagotchi.addStrength(Tamagotchi.PILL_AMOUNT);
        petGrowRecorder.cared(user.getId(), tamagotchi, 0, 1, null, exhaustBefore);
        farmService.progress(user, com.tamagochi.tamagochi.domain.farm.FarmCatalog.Quest.PILL, 1);
        starterQuestService.markDone(user, com.tamagochi.tamagochi.domain.quest.StarterQuest.CARE);

        log.info("알약 먹기 완료 - tamagotchi: {}, strength: {}",
                tamagotchi.getName(), tamagotchi.getStrength());
    }

}