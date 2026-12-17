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
    private static final int ITEM_COST = 5; // 고기·알약 1회 가격(잉크). 한 번에 포만감·파워 +3
    private static final int MAX_TRAINING_CLICKS = 60; // 5초 트레이닝에서 사람이 칠 수 있는 상한(클라이언트 값은 신뢰하지 않음)
    // 트레이닝 1번에 줄어드는 포만감·파워(예전 규칙). 하루 economy.spar.light-rounds-per-day 판까지는 economy.spar.light-cost 만큼 (EconomyRules.sparCost)
    private static final int TRAINING_COST = com.tamagochi.tamagochi.domain.economy.EconomyRules.LEGACY_SPAR_COST;

    private final TamagotchiRepository tamagotchiRepository;
    private final PointService pointService;
    private final TrainingSessionService trainingSessionService;
    private final SparDropService sparDropService;
    private final PromotionService promotionService;
    private final com.tamagochi.tamagochi.service.membership.PainterMembershipService membershipService;
    private final com.tamagochi.tamagochi.service.farm.FarmService farmService; // 농장 오늘의 퀘스트에 먹이기·트레이닝을 센다
    private final com.tamagochi.tamagochi.service.tower.ExpeditionGuard expeditionGuard; // 탑 원정 중에는 집에서 포만감을 채울 수 없다
    private final com.tamagochi.tamagochi.service.quest.StarterQuestService starterQuestService; // 첫걸음 퀘스트: 처음 해 본 것을 적는다
    private final com.tamagochi.tamagochi.service.usage.UsageRecorder usageRecorder; // 사용자 수치용 기록: 부화 · 진화 · 다시 시작
    private final PetFormRecorder petFormRecorder; // 모습 기록: 부화 · 진화 때의 잉크 칸과 스탯 (pet_form)
    private final PetGrowRecorder petGrowRecorder; // 키운 방향 기록: 트레이닝 · 고기 · 알약 수 (pet_grow_day)
    private final java.time.Clock clock; // 알이 된 시각 · 무료로 깨우기 판정은 서버 시계로 본다 (기기 시계를 믿지 않는다)
    private final com.tamagochi.tamagochi.service.economy.DailyPlayService dailyPlayService; // 하루 칸: 오늘 몇 판째 · 먹인 수 (daily_play)
    private final com.tamagochi.tamagochi.domain.economy.EconomyRules economyRules; // 스파링 포만감 · 파워 (economy.spar.*)
    private final EvolutionInk evolutionInk; // 진화의 검은 잉크 · 나만의 끄적이가 자라면 그 단계 그림 그리기

    /**
     * 한 판만큼 회복: 고기·알약을 각각 최대 4개(+12)까지 한꺼번에 먹이고, 실제로 먹인 만큼만 잉크를 받는다(최대 40).
     * 가득 찬 쪽은 먹이지 않는다. 결과 화면의 회복 버튼과 화가 회원 자동 반복이 쓴다.
     */
    @Transactional
    public Tamagotchi recover(User user, String idempotencyKey) {
        Tamagotchi tamagotchi = tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));
        if (tamagotchi.isDead()) throw new IllegalStateException("다마고치가 죽었어요.");
        requireHome(tamagotchi);
        if (tamagotchi.getEvolutionStage() == EvolutionStage.EGG) throw new IllegalStateException("알 상태에서는 회복할 수 없어요.");
        Tamagotchi.Recovery plan = tamagotchi.planRecovery();
        if (plan.items() == 0) throw new IllegalStateException("포만감과 파워가 이미 가득 찼어요.");
        if (plan.meats() > 0) expeditionGuard.requireHomeToFeed(user); // 고기가 들어가는 회복은 탑 원정 중에 할 수 없다 (잉크를 받기 전에 확인)
        dailyPlayService.addCares(user.getId(), plan.items()); // 잉크 퀘스트의 먹이기 세기: 커밋된 뒤에 따로 쓴다 (실패해도 회복을 막지 않는다)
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
        expeditionGuard.requireHomeToFeed(user); // 탑 원정 중에는 싸 간 도시락만 먹는다 (잉크를 받기 전에 확인)
        if (tamagotchi.isFull()) {
            throw new IllegalStateException("배가 불러서 더 먹을 수 없어요.");
        }

        dailyPlayService.addCares(user.getId(), 1); // 잉크 퀘스트의 먹이기 세기: 커밋된 뒤에 따로 쓴다 (실패해도 먹이기를 막지 않는다)

        // 1. 포인트 차감 (멱등성 처리 포함)
        pointService.usePoint(user, ITEM_COST, idempotencyKey);

        // 2. 먹이주기
        java.time.LocalDateTime starveBefore = tamagotchi.getHungryStartedAt();
        tamagotchi.feed();
        petGrowRecorder.cared(user.getId(), tamagotchi, 1, 0, starveBefore, null);
        farmService.progress(user, com.tamagochi.tamagochi.domain.farm.FarmCatalog.Quest.MEAT, 1);
        starterQuestService.markDone(user, com.tamagochi.tamagochi.domain.quest.StarterQuest.CARE);
    }

    /**
     * 알을 깨운다. 첫 알은 그냥 깨우고, 그다음 알부터는 붉은 잉크 {@link Tamagotchi#HATCH_RED_INK}개를 받는다.
     * 다만 알이 된 지 {@link Tamagotchi#freeHatchAfter()}(기본 24시간)가 지났으면 받지 않는다 — 앱이 붉은 잉크로 깨우겠다고 보내도
     * 받지 않는다 (서버 시계로 본다. 이 알을 깨우면 조건이 끝나고, 다시 알이 되면 그때부터 다시 잰다).
     * paysRedInk: 붉은 잉크로 깨우는 것을 아는 앱의 요청. 예전 앱(광고를 보고 깨우던 때)의 요청에서는 받지 않는다 —
     * 그 앱 화면은 붉은 잉크를 받는다고 알린 적이 없다.
     */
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
        tamagotchi.markLegacyEggIfMissing(now); // 알이 된 시각이 없는 알 = 배포 전부터 알이던 끄적이: 이미 기다린 것으로 보고 이번은 무료
        boolean waitedFree = tamagotchi.hatchFreeByWait(now);
        // 스토어판(유료 앱) 사용자에게는 받지 않는다: 붉은 잉크가 없는 앱이다
        if (paysRedInk && !com.tamagochi.tamagochi.domain.auth.StoreUsers.is(user) && !tamagotchi.hatchFree(now)) {
            // 알마다 한 번: 끄적이 ID 는 새 알마다 새로 받는다. 모자라면 여기서 던져 깨우지 않는다
            pointService.useRedInk(user, Tamagotchi.HATCH_RED_INK, "hatch-" + tamagotchi.getPublicId());
        }
        tamagotchi.hatch(); // 알 두드리기는 클라이언트 연출. 서버는 낙서로 올린다
        usageRecorder.petEvent(user.getId(), tamagotchi.getPublicId(), com.tamagochi.tamagochi.domain.usage.PetEventType.HATCH, tamagotchi.getEvolutionStage(), null);
        petFormRecorder.record(user.getId(), tamagotchi);
        log.info("부화 - tamagotchi: {}{}", tamagotchi.getName(), waitedFree ? " (알이 된 지 오래돼 붉은 잉크 없이)" : "");
    }

    /**
     * 진화 가능 구간이면 다음 단계로 진화시킨다. 판정은 서버가 한다.
     * 검은 잉크(스케치 tamagotchi.evolve-ink.child · 완성작 .adult)를 받는다: 모자라면 NOT_ENOUGH_INK 로 거절하고 진화하지 않는다.
     * 구간이 아니면 예전처럼 값을 받지 않고 거절한다
     */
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

    /**
     * 새 알로 다시 시작. 기존 행을 삭제 후 삽입하면 같은 트랜잭션에서 insert가 delete보다 먼저 flush되어
     * 유저당 1개 유니크 제약에 걸리므로, 기존 행을 제자리에서 초기화한다. (팩션은 유지)
     */
    @Transactional
    public Tamagotchi reset(User user) {
        Tamagotchi existing = tamagotchiRepository.findActiveByUserId(user.getId()).orElse(null);
        // 탑 원정 중에는 새로 시작할 수 없다. 죽었거나 없는 끄적이에게 원정 표시가 남아 있으면 원정만 접고 진행한다
        expeditionGuard.requireHomeToRestart(user, existing == null || existing.isDead());
        if (existing == null) {
            return create(user, "끄적이", null);
        }
        String oldPublicId = existing.getPublicId();   // 다시 시작하면 새 ID 를 받는다. 기록에는 그만둔 끄적이를 남긴다
        EvolutionStage oldStage = existing.getEvolutionStage();
        existing.reset(LocalDateTime.now(clock));
        usageRecorder.petEvent(user.getId(), oldPublicId, com.tamagochi.tamagochi.domain.usage.PetEventType.RESTART, oldStage, null);
        return existing;
    }

    /** 삐져서 나간 끄적이를 오늘 달랜다 (하루 한 번 는다). 다 달랬어도 돌아오는 것은 comeBack 으로 따로 부른다 */
    @Transactional
    public Tamagotchi soothe(User user) {
        Tamagotchi pet = tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));
        if (!pet.isDead()) throw new com.tamagochi.tamagochi.exception.CodedException("NOT_SULKING", "삐진 끄적이가 없어요.");
        pet.soothe(java.time.LocalDate.now(clock));
        return pet;
    }

    /**
     * 삐진 끄적이를 데려온다. ad: 광고를 끝까지 보고 바로 (앱이 알린다: 알 깨우기의 광고와 같이 앱을 믿는다), 아니면 SOOTHE_DAYS 번 달랬어야 한다.
     * 거절: NOT_SULKING(떠난 끄적이가 아니다) · NOT_SOOTHED(아직 덜 달랬다)
     */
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

    /** 지금 키우는 끄적이 이름 짓기·바꾸기 */
    @Transactional
    public Tamagotchi rename(User user, String rawName) {
        String name = PetNameRules.clean(rawName);
        Tamagotchi tamagotchi = tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));
        tamagotchi.rename(name);
        log.info("끄적이 이름 - user={}, pet={}", user.getId(), tamagotchi.getPublicId());
        return tamagotchi;
    }

    /** 지금 알을 스타팅 끄적이로 정한다 (그리기 대신). 알일 때만 된다 */
    @Transactional
    public Tamagotchi adoptStarter(User user, String starterId) {
        Tamagotchi tamagotchi = tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));
        tamagotchi.adoptStarter(starterId);
        // 고른 아이는 알에서 태어나지 않는다: 연못에서 만난 그 아이가 바로 낙서로 함께한다 (12/9 주인 "이미 골랐는데 왜 알에서 태어나").
        // 붉은 잉크도 받지 않는다. 예전 앱은 이어서 알을 두드리려다 이미 깨어난 아이를 보고 그대로 홈을 띄운다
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

    /** 테스트 전용: 피드 횟수 없이 다음 진화 단계로 즉시 이동 */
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
        tamagotchi.evolve(next);   // 개발용: 잉크는 받지 않는다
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
        // 알이 된 시각이 없는 알 = 배포 전부터 알이던 끄적이 (서버가 켜질 때 채우지 못한 것): 이미 기다린 것으로 적어 바로 한 번 무료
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

        tamagotchi.sleep(LocalDateTime.now()); // 언제든 잠든다. 피로만큼 자고 혼자 깬다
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

        // 포인트 차감
        pointService.usePoint(user, 3, idempotencyKey);

        tamagotchi.cleanPoop();
        starterQuestService.markDone(user, com.tamagochi.tamagochi.domain.quest.StarterQuest.CLEAN);
        log.info("청소 완료 - tamagotchi: {}", tamagotchi.getName());
    }

    /** 트레이닝을 시작한다. 시작 시각은 서버가 재고, 결과는 이 세션으로만 제출할 수 있다. */
    @Transactional
    public TrainingSession startTraining(User user, String rematchSessionId) {
        Tamagotchi tamagotchi = tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));
        requireTrainable(tamagotchi);
        TrainingSession session = trainingSessionService.start(user);
        // 설욕전이면 지난 상대를, 아니면 (아직 상대가 없을 때만) 내 레벨·위력에 맞춘 새 상대를 정한다
        java.util.Optional<TrainingSession> previous = trainingSessionService.findMine(user, rematchSessionId)
                .filter(TrainingSession::hasEnemy);
        if (previous.isPresent()) session.rematch(previous.get());
        else if (!session.hasEnemy()) session.setEnemy(BattleRules.randomEnemy(tamagotchi.level(), tamagotchi.might()));
        return session;
    }

    // 잉크통에 들어가 있거나 모험을 떠나 있으면 돌보기·훈련을 할 수 없다
    private void requireHome(Tamagotchi tamagotchi) {
        if (tamagotchi.isBathing()) {
            throw new IllegalStateException("잉크통에 들어가 있어요. 꺼낸 뒤에 해 주세요.");
        }
        if (tamagotchi.isAdventuring()) {
            throw new IllegalStateException("모험을 떠나 있어요. 돌아온 뒤에 해 주세요.");
        }
    }

    /** 트레이닝을 못 하는 조건은 TrainBlock 한 곳에 있다 (광장 사냥과 같이 쓴다) */
    private void requireTrainable(Tamagotchi tamagotchi) {
        TrainBlock block = TrainBlock.of(tamagotchi);
        if (block != null) throw new IllegalStateException(block.message());
    }

    @Transactional
    public TrainingResult training(User user, String sessionId, int clickCount, String idempotencyKey) {
        Tamagotchi tamagotchi = tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));

        requireTrainable(tamagotchi);
        EvolutionStage stageBefore = tamagotchi.getEvolutionStage();
        // 서버가 발급한 세션으로, 시작 후 10초가 지난 뒤에만 한 번 제출할 수 있다
        TrainingSession session = trainingSessionService.consume(user, sessionId);

        // 스파링 판정: 컨디션은 트레이닝 소모 전 값. 상대와 운은 시작할 때 정해 둔 값
        int taps = Math.min(Math.max(clickCount, 0), MAX_TRAINING_CLICKS);
        if (!session.hasEnemy()) session.setEnemy(BattleRules.randomEnemy(tamagotchi.level(), tamagotchi.might()));
        int condition = tamagotchi.sparCondition(); // 지저분하면 깎인다 (DebuffRules)
        double myPower = BattleRules.power(tamagotchi.might(), taps, condition, session.getMyLuck());
        double enemyPower = BattleRules.power(session.getEnemyMight(), session.getEnemyTaps(), session.getEnemyCondition(), session.getEnemyLuck());
        boolean win = myPower > enemyPower;

        // 트레이닝 소모: 오늘 몇 판째인가로 정한다 (가벼운 판이면 economy.spar.light-cost, 아니면 10씩). 세션이 받아들여진 뒤에만 센다
        // 가벼운 스파링이 켜져 있으면 상한이 읽으니 같은 트랜잭션에서, 끄적이 · 지갑을 고치기 전에 센다 (잠금 순서).
        // 꺼져 있으면(기본) 커밋 뒤에 따로 센다: 세기가 실패해도 스파링은 예전 값으로 끝난다 (round = 0).
        // 하루 칸 점검을 통과하지 못한 서버도 꺼진 쪽으로 돈다 (DailyPlayService.inlineReady: 안전판)
        int round = 0;
        if (economyRules.sparLightOn() && dailyPlayService.inlineReady()) round = dailyPlayService.addSpar(user.getId());
        else dailyPlayService.addSparLater(user.getId());
        int cost = economyRules.sparCost(round);
        tamagotchi.consumeForTraining(cost, cost);
        tamagotchi.addFatigue(Tamagotchi.FATIGUE_TRAINING);
        farmService.progress(user, com.tamagochi.tamagochi.domain.farm.FarmCatalog.Quest.TRAIN, 1);
        starterQuestService.markDone(user, com.tamagochi.tamagochi.domain.quest.StarterQuest.TRAIN);

        // 리워드 계산 (진화 단계별 + 클릭 수 기반)
        int baseReward = switch (tamagotchi.getEvolutionStage()) {
            case BABY -> 1;
            case CHILD -> 2;
            case ADULT -> 3;
            default -> 0;
        };

        // 클릭 수 5번당 1포인트 추가 (5초 트레이닝)
        int bonusReward = taps / 5;
        int totalReward = baseReward + bonusReward;
        boolean painter = membershipService.isPainter(user.getId());
        if (painter) totalReward *= 2; // 화가 회원: 잉크 보상 2배

        // 포인트 지급 (idempotencyKey-earn 으로 차감과 분리)
        pointService.earnPoint(user, totalReward, idempotencyKey + "-earn");

        // 경험치는 바로 받고(이기면 보너스), 광고를 보면 기본 경험치만큼 더 받는다. 위력·무게도 바로 바뀐다
        int mightBefore = tamagotchi.might();
        evolutionInk.gate(user, tamagotchi); // 구간 끝을 넘겨 저절로 진화하면 검은 잉크를 받는다 (모자라면 레벨이 구간 끝에서 멈춘다)
        Tamagotchi.TrainingGain gain = tamagotchi.train(taps, win);
        if (painter) tamagotchi.claimExp(); // 화가 회원: 광고 없이 경험치 2배 (광고로 받던 몫을 바로 받는다)
        evolutionInk.grown(tamagotchi);
        usageRecorder.stageChanged(user.getId(), tamagotchi, stageBefore); // 구간 끝을 넘겨 저절로 진화했으면 사건 기록에 남긴다
        petFormRecorder.record(user.getId(), tamagotchi);
        petGrowRecorder.trained(user.getId(), tamagotchi);

        // 완성작의 트레이닝 결과는 프로모션 대상 여부를 판정한다 (꺼져 있으면 null)
        PromotionOutcome promotion = tamagotchi.getEvolutionStage() == EvolutionStage.ADULT
                ? promotionService.evaluate(user, session.getId(), taps)
                : null;

        // 이기면 상대가 잉크 조각을 떨어뜨릴 수 있다 (낮은 고정 확률, 성적과 무관)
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
                // 가벼운 스파링이 켜져 있을 때만 싣는다 (기본 설정이면 응답이 2026-11 과 같다)
                .cost(economyRules.sparLightRoundsPerDay() > 0 ? cost : null)
                .lightLeft(economyRules.sparLightRoundsPerDay() > 0 ? Math.max(0, economyRules.sparLightRoundsPerDay() - round) : null)
                .build();
    }

    /** 개발용: 다음 레벨까지 남은 경험치를 바로 넣는다 */
    @Transactional
    public Tamagotchi devLevelUp(User user) {
        Tamagotchi tamagotchi = tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));
        EvolutionStage stageBefore = tamagotchi.getEvolutionStage();
        tamagotchi.addExp(tamagotchi.expToNext() - tamagotchi.exp());   // 개발용: 구간 끝을 넘겨도 잉크는 받지 않는다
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

        dailyPlayService.addCares(user.getId(), 1); // 잉크 퀘스트의 먹이기 세기: 커밋된 뒤에 따로 쓴다 (실패해도 알약을 막지 않는다)

        // 포인트 차감
        pointService.usePoint(user, ITEM_COST, idempotencyKey);

        // 스트렝스 증가
        java.time.LocalDateTime exhaustBefore = tamagotchi.getStrengthEmptySince();
        tamagotchi.addStrength(Tamagotchi.PILL_AMOUNT);
        petGrowRecorder.cared(user.getId(), tamagotchi, 0, 1, null, exhaustBefore);
        farmService.progress(user, com.tamagochi.tamagochi.domain.farm.FarmCatalog.Quest.PILL, 1);
        starterQuestService.markDone(user, com.tamagochi.tamagochi.domain.quest.StarterQuest.CARE);

        log.info("알약 먹기 완료 - tamagotchi: {}, strength: {}",
                tamagotchi.getName(), tamagotchi.getStrength());
    }

}