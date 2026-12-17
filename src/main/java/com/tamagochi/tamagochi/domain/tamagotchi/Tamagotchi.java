package com.tamagochi.tamagochi.domain.tamagotchi;

import com.tamagochi.tamagochi.domain.user.User;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.concurrent.ThreadLocalRandom;

// 바뀐 열만 쓴다: 스케줄러가 읽어 둔 사이 사냥이 올린 경험치 · 레벨을 옛 값으로 덮어쓰지 않도록
@org.hibernate.annotations.DynamicUpdate
@Entity
@Table(name = "tamagotchi", indexes = @Index(name = "idx_tamagotchi_user", columnList = "user_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Builder
@AllArgsConstructor
public class Tamagotchi {

    public static final int INITIAL_HUNGER = 50;
    public static final int INITIAL_STRENGTH = 50;
    public static final int FEED_AMOUNT = 3;  // 고기 1회 포만감 회복량
    public static final int PILL_AMOUNT = 3;  // 알약 1회 파워 회복량
    public static final String DEFAULT_NAME = "끄적이";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 한 유저가 여러 마리를 가질 수 있게 다대일. 지금 키우는 끄적이는 status = ACTIVE인 가장 최근 행이다
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false)
    private String name;

    /**
     * 밖으로 보이는 끄적이 ID (무작위 32자). S3 그림 경로·배틀 등 외부에는 DB 번호나 tossUserId 대신 이 값만 쓴다.
     * 새로 시작(reset)하면 새 끄적이로 보고 새 값을 받는다. 예전 행은 null이었다가 서버가 켜질 때 채운다 (PetIdentityMigration).
     */
    @Column(name = "public_id", length = 32, unique = true)
    @Builder.Default
    private String publicId = newPublicId();

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10, columnDefinition = "varchar(10) not null default 'ACTIVE'")
    @Builder.Default
    private PetStatus status = PetStatus.ACTIVE;

    public static String newPublicId() {
        return java.util.UUID.randomUUID().toString().replace("-", "");
    }

    /** 예전 행 채우기용 */
    public boolean assignPublicIdIfMissing() {
        if (this.publicId != null) return false;
        this.publicId = newPublicId();
        return true;
    }

    public void rename(String name) {
        this.name = name;
    }

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private EvolutionStage evolutionStage;

    @Column(nullable = false)
    private int hunger; // 0~100 (0=포만감 최대, 100=굶주림. 포만감 = 100 - hunger)

    @Column(nullable = false)
    private int strength; // 0~100 (트레이닝 가능 조건)

    @Column(nullable = false)
    private int poopCount; // VitalsRule.maxPoop에서 더 늘지 않는다. 완성작 전에는 maxPoop 이상이면 떠난다. 5개부터 지저분함 디버프 (DebuffRules)

    @Column(nullable = false)
    private int feedCount;

    // 예전 진화 게이지. 레벨이 생기기 전 행의 레벨을 정할 때만 읽는다 (ensureLevel). 새로 쌓지 않는다
    @Column(nullable = false, columnDefinition = "integer default 0")
    private int evoGauge;

    @Column(nullable = false, columnDefinition = "integer default 0")
    private int pendingEvoGain;

    // 레벨·경험치·무게·위력 (규칙은 LevelRules). 기존 행은 null이고, 처음 읽거나 바꿀 때 ensureLevel()이 채운다
    @Column(name = "level")
    private Integer level;
    @Column(name = "exp")
    private Integer exp;               // 지금 레벨에서 쌓은 경험치
    @Column(name = "stage_start_level")
    private Integer stageStartLevel;   // 지금 단계를 시작한 레벨. 진화 가능 구간은 여기서 LevelRules.zoneSpan만큼 위다
    @Column(name = "pending_exp")
    private Integer pendingExp;        // 마지막 훈련으로 받을 수 있게 된 경험치. 광고를 봐야 받는다

    /** 알 하나를 깨우는 데 드는 붉은 잉크 (첫 알은 받지 않는다) */
    public static final int HATCH_RED_INK = 1;
    // 이 사람이 지금까지 알을 깨운 횟수. 새 알로 다시 시작해도 이어 센다. 이 열이 생기기 전 행은 null 이다
    @Column(name = "hatch_count")
    private Integer hatchCount;
    /**
     * 알이 된 시각 (서버 시계). 처음 만들 때 · 다시 시작 · 다시 그리기로 알이 될 때 적고, 깨어나면 비운다.
     * 알이 된 뒤 {@link #freeHatchAfter()}(기본 24시간)가 지나면 붉은 잉크 없이 깨운다 — 알마다 한 번, 다시 알이 되면 그때부터 다시 잰다.
     * 이 열이 생기기 전(이 기능을 배포하기 전)부터 알이던 끄적이는 null 이다: 이미 기다린 것으로 보고 바로 한 번 무료로 깨운다 ({@link #markLegacyEggIfMissing}).
     * 배포 뒤에 알이 되는 길(만들기 · 다시 시작 · 다시 그리기)은 늘 시각을 적으므로, 시각이 없는 알은 모두 배포 전부터 알이던 것이다.
     */
    @Column(name = "egg_since")
    private LocalDateTime eggSince;
    @Column(name = "weight_dg")
    private Integer weightDg;          // 무게 (dg, 데이터그램)
    @Column(name = "might")
    private Integer might;             // 위력. 레벨 업마다 크게, 트레이닝마다 조금 오른다. 스파링 승패의 가장 큰 변수
    @Column(name = "spar_wins")
    private Integer sparWins;          // 스파링 승 (기존 행은 null = 0)
    @Column(name = "spar_losses")
    private Integer sparLosses;

    // 만나서 배틀(친구와 QR 맞대기) 전적. 이번 단계에서만 센다 (진화하면 0부터, 진화할 때 쓴다). 기존 행은 null = 0
    @Column(name = "battle_wins")
    private Integer battleWins;
    @Column(name = "battle_losses")
    private Integer battleLosses;

    private LocalDateTime lastFedAt;
    private LocalDateTime lastPoopAt;
    private LocalDateTime hungryStartedAt; // 포만감이 0(hunger=100)이 된 시각 (완성작 전의 사망 판정용. 완성작은 기록만 하고 떠나지 않는다)
    private LocalDateTime strengthEmptySince; // 파워가 0이 된 시각 (완성작 전의 사망 판정용. 완성작은 기록만 한다)
    private LocalDateTime lastHungerTickAt; // 포만감 감소 기준 시각
    private LocalDateTime lastStrengthTickAt; // 파워 감소 기준 시각
    private LocalDateTime deadAt; // 사망 시각 (null이면 생존). 완성작(ADULT)은 새로 채워지지 않는다 (2026-11-17)
    private LocalDateTime lastVitalsTickAt; // 마지막으로 시간 경과를 반영한 시각 (서버 중단 감지용)

    /** 영업부에서 되사 온 아이: 잡혀갈 때 닿았던 단계 (CHILD · ADULT). 그 단계까지의 진화 값이 싸다. 아니면 null */
    @Column(name = "cheap_evolve_upto", length = 10)
    private String cheapEvolveUpto;

    /** 삐져서 나간 끄적이를 달랜 날 수 (하루에 한 번 는다. 돌아오거나 새로 시작하면 비운다) */
    @Column(name = "soothe_count")
    private Integer sootheCount;
    /** 마지막으로 달랜 날 (한국 날짜) */
    @Column(name = "soothed_on")
    private java.time.LocalDate soothedOn;
    private LocalDateTime sleptAt; // 마지막으로 불을 끈(잠든) 시각

    @Column(nullable = false)
    private boolean sleeping;

    // 마지막으로 트레이닝(스파링)한 시각. 너무 오래 안 하면 "좀이 쑤신다" 알림을 보낸다. 예전 행은 null (알림 쪽에서 처음 본 때로 채운다)
    @Column(name = "last_trained_at")
    private LocalDateTime lastTrainedAt;

    /** 트레이닝 기록이 없던 예전 끄적이: 처음 본 때를 기준으로 삼는다 (켜자마자 "심심해요"가 가지 않게) */
    public void markTrainingBaseline(LocalDateTime now) {
        if (this.lastTrainedAt == null) this.lastTrainedAt = now;
    }

    // 자는 모습 이미지를 만든 단계 (비트: BABY 1, CHILD 2, ADULT 4). 하나라도 있으면 값을 낸 것이라 다른 단계는 무료다. 죽어서 새로 시작하면 비운다.
    @Column(name = "sleep_image_mask")
    private Integer sleepImageMask;

    // 자는 모습을 무료로 다시 만든 단계 (같은 비트). 이미지는 기기에만 저장되어, 만드는 도중 앱을 닫거나 저장 공간이 모자라면
    // 값은 냈는데 이미지가 없을 수 있다. 그때 단계마다 한 번 무료로 다시 만들 수 있다. 죽어서 새로 시작하면 비운다.
    @Column(name = "sleep_image_redo_mask")
    private Integer sleepImageRedoMask;

    private static int sleepBit(EvolutionStage stage) {
        return switch (stage) {
            case BABY -> 1;
            case CHILD -> 2;
            case ADULT -> 4;
            default -> 0;
        };
    }

    public boolean isSleepImageUnlocked() {
        return this.sleepImageMask != null && this.sleepImageMask != 0;
    }

    // 자는 모습을 잉크로 샀는가. null이면 예전 행: 그때는 잉크로만 살 수 있었으니 하나라도 만들었으면 잉크로 산 것이다.
    // 화가 회원으로 만들면 false로 둔다 (환불되면 거둬야 하고, 해지 뒤에는 새로 만들 수 없다)
    @Column(name = "sleep_image_ink_paid")
    private Boolean sleepImageInkPaid;

    /** 잉크로 산 자는 모습이 있다: 회원이 아니어도 다음 단계를 계속 무료로 만든다 */
    public boolean isSleepImagePaidByInk() {
        return this.sleepImageInkPaid == null ? isSleepImageUnlocked() : this.sleepImageInkPaid;
    }

    /** 화가 회원으로 자는 모습을 만들기 시작했다 (잉크로 산 적이 없을 때만 표시한다) */
    public void markSleepImageByMember() {
        if (!isSleepImagePaidByInk()) this.sleepImageInkPaid = false;
    }

    /** 화가 회원이 환불·회수되면 회원으로 만든 자는 모습 기록을 거둔다 (잉크로 산 것은 그대로) */
    public void revokeMemberSleepImages() {
        if (isSleepImagePaidByInk()) return;
        this.sleepImageMask = 0;
        this.sleepImageRedoMask = 0;
    }

    public boolean hasSleepImage(EvolutionStage stage) {
        return this.sleepImageMask != null && (this.sleepImageMask & sleepBit(stage)) != 0;
    }

    /** 이 단계의 자는 모습 만들기를 시작했다고 기록한다 (같은 단계를 두 번 만들 수 없다) */
    public void markSleepImage(EvolutionStage stage) {
        this.sleepImageMask = (this.sleepImageMask == null ? 0 : this.sleepImageMask) | sleepBit(stage);
    }

    /** 만들기에 실패했을 때 되돌린다 */
    public void clearSleepImage(EvolutionStage stage) {
        this.sleepImageMask = (this.sleepImageMask == null ? 0 : this.sleepImageMask) & ~sleepBit(stage);
    }

    public boolean hasSleepImageRedo(EvolutionStage stage) {
        return this.sleepImageRedoMask != null && (this.sleepImageRedoMask & sleepBit(stage)) != 0;
    }

    /** 이 단계의 자는 모습을 무료로 다시 만들기 시작했다고 기록한다 (단계마다 한 번) */
    public void markSleepImageRedo(EvolutionStage stage) {
        this.sleepImageRedoMask = (this.sleepImageRedoMask == null ? 0 : this.sleepImageRedoMask) | sleepBit(stage);
    }

    /** 다시 만들기에 실패했을 때 되돌린다 (다시 시도할 수 있게) */
    public void clearSleepImageRedo(EvolutionStage stage) {
        this.sleepImageRedoMask = (this.sleepImageRedoMask == null ? 0 : this.sleepImageRedoMask) & ~sleepBit(stage);
    }

    /** 무료로 다시 만들 수 있는 단계: 이미 만들었고 아직 다시 만들지 않은 단계 */
    public java.util.List<String> sleepImageRedoStages() {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (EvolutionStage st : new EvolutionStage[]{EvolutionStage.BABY, EvolutionStage.CHILD, EvolutionStage.ADULT}) {
            if (hasSleepImage(st) && !hasSleepImageRedo(st)) out.add(st.name());
        }
        return out;
    }

    public java.util.List<String> sleepImageStages() {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (EvolutionStage st : new EvolutionStage[]{EvolutionStage.BABY, EvolutionStage.CHILD, EvolutionStage.ADULT}) {
            if (hasSleepImage(st)) out.add(st.name());
        }
        return out;
    }

    // 졸린 시간대: 끄적이마다 밤 9시~새벽 1시 중 한 시각에 시작해 8시간. 이 동안에만 불을 끄면 잠든다. 기존 행은 null(id로 정한다).
    public static final int[] SLEEPY_START_HOURS = {21, 22, 23, 0, 1};
    public static final int SLEEPY_HOURS = 8;
    // 자는 동안 포만감·파워는 이 배만큼 느리게 줄고, 응가는 멈춘다 (예전 규칙, 지금은 자는 동안 모두 멈춘다)
    public static final int SLEEP_DECAY_SLOWDOWN = 3;

    // ── 피로 (0~100): 얼마나 잘지와 언제 혼자 깰지를 정한다
    public static final double FATIGUE_PER_AWAKE_HOUR = 4;   // 깨어 있는 1시간
    public static final int FATIGUE_TRAINING = 10;            // 트레이닝 1판
    public static final int FATIGUE_BATTLE = 10;              // 친구 배틀 1판
    public static final int FATIGUE_FEED = 1;                 // 고기·알약 1번
    public static final Duration SLEEP_MAX = Duration.ofHours(7);   // 피로 100이면 7시간 자고 다 풀린다
    public static final Duration SLEEP_MIN = Duration.ofMinutes(20);
    public static final int SLEEPY_FATIGUE = 70;              // 이 이상이면 졸려 한다
    @Column(name = "fatigue")
    private Double fatigue;
    @Column(name = "fatigue_at")
    private LocalDateTime fatigueAt;  // 피로를 마지막으로 계산한 시각
    @Column(name = "wake_at")
    private LocalDateTime wakeAt;     // 자는 중이면 혼자 깨는 시각
    @Column(name = "sleepy_start_hour")
    private Integer sleepyStartHour;

    public int sleepyStartHour() {
        if (this.sleepyStartHour != null) return this.sleepyStartHour;
        long seed = this.id == null ? 0 : this.id;
        return SLEEPY_START_HOURS[(int) Math.floorMod(seed, (long) SLEEPY_START_HOURS.length)];
    }

    /** 지금이 이 끄적이의 졸린 시간대인가 */
    public boolean isSleepyTime(LocalDateTime now) {
        return Math.floorMod(now.getHour() - sleepyStartHour(), 24) < SLEEPY_HOURS;
    }

    /** 피곤한데 아직 깨어 있다 (불을 꺼 달라고 보챈다) */
    public boolean isSleepy(LocalDateTime now) {
        return !this.sleeping && !isDead() && this.evolutionStage != EvolutionStage.EGG && fatigue() >= SLEEPY_FATIGUE;
    }

    public static int randomSleepyStartHour() {
        return SLEEPY_START_HOURS[ThreadLocalRandom.current().nextInt(SLEEPY_START_HOURS.length)];
    }

    // 잉크통 충전 중. 이 동안은 잠잘 때처럼 시간이 흐르지 않고 돌보기·훈련을 할 수 없다. 기존 행은 null.
    @Column(name = "bathing")
    private Boolean bathing;

    public boolean isBathing() {
        return Boolean.TRUE.equals(this.bathing);
    }

    public void setBathing(boolean bathing) {
        this.bathing = bathing;
    }

    // 끄적랜드 모험 중. 잉크통과 같이 시간이 흐르지 않고 돌보기·훈련을 할 수 없다. 기존 행은 null.
    @Column(name = "adventuring")
    private Boolean adventuring;

    public boolean isAdventuring() {
        return Boolean.TRUE.equals(this.adventuring);
    }

    public void setAdventuring(boolean adventuring) {
        this.adventuring = adventuring;
    }

    // 다음 진화에 반영할 대표 잉크 (끄적랜드 보관함에서 고른다). 모두 비어 있어도 된다. 진화하면 비운다.
    @Column(name = "ink_main", length = 40)
    private String inkMain;      // 특정 잉크 1칸: 무엇이 되는가
    @Column(name = "ink_family1", length = 40)
    private String inkFamily1;   // 계열 잉크 2칸: 어떤 느낌인가
    @Column(name = "ink_family2", length = 40)
    private String inkFamily2;

    // 전설 잉크로 진화한 적이 있으면 끄적이 둘레에 금테 + 반짝이를 바른다 (앱 연출). 한 번 켜지면 이 끄적이는 계속 켜져 있다. 기존 행은 null
    @Column(name = "legend_glow")
    private Boolean legendGlow;

    public boolean legendGlow() {
        return Boolean.TRUE.equals(legendGlow);
    }

    public void setInkLoadout(String main, String family1, String family2) {
        this.inkMain = main;
        this.inkFamily1 = family1;
        this.inkFamily2 = family2;
    }

    // 갓 태어난 끄적이가 마음에 안 들 때 다시 그리기. 하루 횟수를 센다 (reset으로 지우지 않는다). 기존 행은 null.
    public static final int REDRAWS_PER_DAY = 2;
    @Column(name = "redraw_date")
    private LocalDate redrawDate;
    @Column(name = "redraw_count")
    private Integer redrawCount;

    // 진화 후보 모습 다시 그리기. 후보는 구간에 들어설 때 한 번만 그리고, 유저가 누를 때만 다시 그린다 (이미지 비용). 하루 횟수를 센다
    public static final int CANDIDATE_REDRAWS_PER_DAY = 2;
    @Column(name = "candidate_redraw_date")
    private LocalDate candidateRedrawDate;
    @Column(name = "candidate_redraw_count")
    private Integer candidateRedrawCount;

    public int candidateRedrawsLeft(LocalDate today, int perDay) {
        int used = today.equals(this.candidateRedrawDate) && this.candidateRedrawCount != null ? this.candidateRedrawCount : 0;
        return Math.max(0, perDay - used);
    }

    /** 진화 가능 구간에서만, 하루 횟수 안에서 후보 다시 그리기를 하나 쓴다 */
    public void useCandidateRedraw(LocalDate today, int perDay) {
        if (!isInEvolutionZone()) throw new IllegalStateException("진화할 수 있을 때만 다시 그릴 수 있어요.");
        int left = candidateRedrawsLeft(today, perDay);
        if (left <= 0) throw new IllegalStateException("오늘은 더 다시 그릴 수 없어요. 내일 다시 해 주세요.");
        this.candidateRedrawCount = perDay - left + 1;
        this.candidateRedrawDate = today;
    }

    public int redrawsLeft(LocalDate today) {
        int used = today.equals(this.redrawDate) && this.redrawCount != null ? this.redrawCount : 0;
        return Math.max(0, REDRAWS_PER_DAY - used);
    }

    /** 낙서일 때만, 하루 횟수 안에서 알로 되돌린다. 그림은 클라이언트가 다시 그린다 */
    public void redraw(LocalDate today) {
        redraw(today, LocalDateTime.now());
    }

    /** now: 알이 된 시각으로 적는다 (서버 시계) */
    public void redraw(LocalDate today, LocalDateTime now) {
        if (this.evolutionStage != EvolutionStage.BABY || isDead()) {
            throw new IllegalStateException("갓 태어난 끄적이만 다시 그릴 수 있어요.");
        }
        int left = redrawsLeft(today);
        if (left <= 0) throw new IllegalStateException("오늘은 더 다시 그릴 수 없어요. 내일 다시 해 주세요.");
        this.redrawCount = REDRAWS_PER_DAY - left + 1;
        this.redrawDate = today;
        reset(now);
    }

    @Column(length = 50)
    private String faction;

    // 스타팅 끄적이로 키우는 중이면 그 id (StarterCatalog). 그리지 않고 받은 아이라 원본 그림이 없다. 새 알이 되면 비운다
    @Column(name = "starter_id", length = 20)
    private String starterId;

    // 값을 내고 그린 "나만의 끄적이"(OwnDoodle.publicId)를 데려와 키우는 중이면 그 id. 세 단계의 그림이 이미 있어 자랄 때 그리지 않는다. 새 알이 되면 비운다
    @Column(name = "own_doodle_id", length = 32)
    private String ownDoodleId;

    // 소화한 양: 시간이 지나 포만감이 줄어든 만큼이 쌓인다 (배가 차 있어야 쌓이고, 몰아 먹여도 빨라지지 않는다). 침공의 기본 숫자가 된다 (InvasionRules).
    // 새 알이 되면 0으로 돌아간다. 이 칸이 생기기 전의 행은 비어 있다(0)
    @Column(name = "digested")
    private Integer digested;

    // 병 (SickRules): 걸린 시각 · 낫기 시작한 시각. 둘 다 비어 있으면 건강하다
    @Column(name = "sick_since")
    private LocalDateTime sickSince;
    @Column(name = "mend_since")
    private LocalDateTime mendSince;

    public int digested() {
        return this.digested == null ? 0 : this.digested;
    }

    /**
     * 지금의 병. 저장된 시각(1분마다 applyTime 이 맞춘다)에 지금의 파워를 겹쳐 본다: 방금 알약을 먹였으면 다음 틱을 기다리지 않고 낫는 중으로 보인다
     */
    public SickRules.Sick sick(LocalDateTime now) {
        if (isDead() || this.evolutionStage == EvolutionStage.EGG) return SickRules.Sick.NONE;
        if (this.strength < SickRules.SICK_BELOW) return new SickRules.Sick(SickRules.State.SICK, 0);
        if (this.sickSince == null) return SickRules.Sick.NONE;
        if (this.mendSince == null) {
            return this.strength >= SickRules.MEND_AT ? new SickRules.Sick(SickRules.State.MEND, SickRules.MEND.toSeconds()) : new SickRules.Sick(SickRules.State.SICK, 0);
        }
        long left = Duration.between(now, this.mendSince.plus(SickRules.MEND)).toSeconds();
        return left <= 0 ? SickRules.Sick.NONE : new SickRules.Sick(SickRules.State.MEND, left);
    }

    /** 병의 시각을 지금의 파워에 맞춘다 (걸림 · 낫기 시작 · 다 나음) */
    private void tickSick(LocalDateTime now) {
        if (this.strength < SickRules.SICK_BELOW) {
            if (this.sickSince == null) this.sickSince = now;
            this.mendSince = null;
            return;
        }
        if (this.sickSince == null) return;
        if (this.mendSince == null && this.strength >= SickRules.MEND_AT) this.mendSince = now;
        if (this.mendSince != null && !now.isBefore(this.mendSince.plus(SickRules.MEND))) {
            this.sickSince = null;
            this.mendSince = null;
        }
    }

    /** 개발 · 테스트: 소화한 양과 파워를 정해 놓는다 (병의 시각은 다음 applyTime 이 맞춘다) */
    public void devCondition(Integer digested, Integer strength, LocalDateTime now) {
        tickSick(now);   // 바꾸기 전의 상태부터 적는다 (아픈 채로 있었으면 걸린 것으로)
        if (digested != null) this.digested = Math.max(0, digested);
        if (strength != null) this.strength = Math.max(0, Math.min(100, strength));
        tickSick(now);
    }

    public boolean isStarter() {
        return this.starterId != null;
    }

    public boolean isOwnDoodle() {
        return this.ownDoodleId != null;
    }

    /**
     * 아직 남에게 보이면 안 되는 그림인가 (2026-12-17 주인: "진화 전 낙서들은 표절 위험이 매우 높아서 광장에 못 나가게").
     * 사람이 그리거나 사진으로 만든 끄적이의 낙서 단계는 원본을 가장 닮았다 → 스케치로 자란 뒤에만 광장 · 하루 이야기처럼 남의 화면에 나간다.
     * 마을 끄적이(스타팅)는 우리 그림이라 낙서 단계에도 나간다. 알은 그림 대신 알 모양으로 구경만 하니 막지 않는다.
     * 자랐는데 자란 그림이 아직 없는 나만의 끄적이도 막는다 (그 사이에는 낙서 그림이 대신 나간다).
     */
    public boolean notYetShown() {
        if (isStarter() || this.evolutionStage == null || this.evolutionStage == EvolutionStage.EGG) return false;
        if (this.evolutionStage == EvolutionStage.BABY) return true;
        String key = getCurrentImageKey();
        return isOwnDoodle() && (key == null || key.isBlank());
    }

    /** 그림이 이미 다 있는 끄적이 (스타팅 · 값을 내고 그린 나만의 끄적이): 깨어나고 자랄 때 그림을 새로 만들지 않는다 */
    public boolean isReadyMade() {
        return isStarter() || isOwnDoodle();
    }

    /**
     * 이 알을 값을 내고 그린 나만의 끄적이로 정한다 (알일 때만). 세 단계의 그림 키 · 바라보는 쪽 · 밑그림을 알에 적어 둔다:
     * 지금 단계의 그림은 늘 단계에 맞는 키에서 읽으니, 자랄 때 그림이 따라 바뀐다
     */
    public void adoptOwnDoodle(com.tamagochi.tamagochi.domain.owndoodle.OwnDoodle d) {
        // 낙서 옆모습만 있으면 된다: 스케치 · 완성작은 자랄 때 그리고, 다 그리면 OwnDoodleService.painted 가 이 끄적이에도 적는다
        if (!d.hatchable()) throw new IllegalStateException("아직 그리는 중이에요.");
        if (isDead()) throw new IllegalStateException("다마고치가 죽었어요.");
        if (this.evolutionStage != EvolutionStage.EGG) throw new IllegalStateException("알 상태가 아닙니다.");
        this.ownDoodleId = d.getPublicId();
        this.starterId = null;
        for (String stage : com.tamagochi.tamagochi.domain.owndoodle.OwnDoodle.STAGES) {
            saveStageImageKey(stage, d.key(stage));
            saveStageFacing(stage, d.facing(stage));
        }
        this.sketchImageKey = d.getSketchKey();
        this.pendingImageKey = null;
        this.pendingImageStage = null;
    }

    /** 이 알을 스타팅 끄적이로 정한다 (알일 때만: 깨어난 뒤에는 바꾸지 못한다). 같은 알에서 다른 아이로 바꾸는 것은 된다 */
    public void adoptStarter(String starterId) {
        if (!StarterCatalog.has(starterId)) throw new IllegalArgumentException("모르는 스타팅 끄적이예요.");
        if (isDead()) throw new IllegalStateException("다마고치가 죽었어요.");
        if (this.evolutionStage != EvolutionStage.EGG) throw new IllegalStateException("알 상태가 아닙니다.");
        this.starterId = starterId;
    }

    @Column(columnDefinition = "LONGTEXT")
    private String babyImageBase64;

    @Column(columnDefinition = "LONGTEXT")
    private String childImageBase64;

    @Column(columnDefinition = "LONGTEXT")
    private String adultImageBase64;

    @CreationTimestamp
    private LocalDateTime createdAt;

    public void saveFaction(String faction) {
        this.faction = faction;
    }

    // S3에 올린 그림의 키 (CDN 주소는 서버 설정으로 붙인다). 키가 생기면 같은 단계의 base64는 지운다
    @Column(name = "baby_image_key", length = 200)
    private String babyImageKey;

    @Column(name = "child_image_key", length = 200)
    private String childImageKey;

    @Column(name = "adult_image_key", length = 200)
    private String adultImageKey;

    // 유저가 그린 원본 그림. 폰 저장소가 지워져도 이걸로 되살리고 다음 진화를 만든다
    @Column(name = "sketch_image_key", length = 200)
    private String sketchImageKey;

    // 서버가 다음 단계 그림을 미리 만들어 S3에 올려 둔 것 (진화 후보·부화 전 낙서). 그 단계가 되는 순간 현재 그림이 된다.
    // 그래서 진화 직후에도 서버에 그림이 있다 (전에는 폰이 다시 올려 줄 때까지 비어 있었다)
    @Column(name = "pending_image_key", length = 200)
    private String pendingImageKey;
    @Column(name = "pending_image_stage", length = 10)
    private String pendingImageStage;

    // 그림 보강하기(RetouchService): 모습마다 처음 그림 키 · 보강한 그림 키 · 고친 칸 · 마지막 저장 때. 보강한 적 없으면 null.
    // 그림 키가 다른 길로 바뀌면(다시 그리기 등) 그 모습의 기록은 지난 것으로 보고 쓰지 않는다
    @Column(name = "retouch_json", columnDefinition = "TEXT")
    private String retouchJson;

    public void saveRetouchJson(String json) {
        this.retouchJson = json;
    }

    /** 이 모습(baby | child | adult) 그림의 S3 키. 없으면 null */
    public String stageImageKey(String stage) {
        return switch (stage) {
            case "baby"  -> babyImageKey;
            case "child" -> childImageKey;
            case "adult" -> adultImageKey;
            default -> throw new IllegalArgumentException("알 수 없는 단계예요.");
        };
    }

    private static String stageName(EvolutionStage stage) {
        return switch (stage) {
            case BABY -> "baby";
            case CHILD -> "child";
            case ADULT -> "adult";
            case EGG -> null;
        };
    }

    // 단계 그림이 바라보는 쪽: left | right | front (모르면 null). 그림을 만들 때 분석해 적어 둔다.
    // 전에는 폰에만 있어서, 폰 저장소가 지워지거나 서버에서 그림을 되살리면 방향을 잃고 광장·배틀에서 뒤로 걸었다
    @Column(name = "baby_facing", length = 5)
    private String babyFacing;
    @Column(name = "child_facing", length = 5)
    private String childFacing;
    @Column(name = "adult_facing", length = 5)
    private String adultFacing;
    // 아직 되지 않은 단계의 그림 방향 (진화 후보·부화 전 낙서). 그 단계가 되는 순간 현재 방향이 된다
    @Column(name = "pending_facing", length = 5)
    private String pendingFacing;
    @Column(name = "pending_facing_stage", length = 10)
    private String pendingFacingStage;

    public static boolean isFacing(String facing) {
        return "left".equals(facing) || "right".equals(facing) || "front".equals(facing);
    }

    /** 서버가 방금 만든 그림의 방향을 받아 둔다. 지금 단계면 바로, 아니면 맡아 두었다가 그 단계가 될 때 쓴다 (keepGeneratedImage와 같은 규칙) */
    public void keepGeneratedFacing(String stage, String facing) {
        if (!isFacing(facing)) facing = null; // 분석하지 못한 새 그림: 앞 그림의 방향을 남기지 않는다
        if (stage.equals(stageName(this.evolutionStage))) {
            saveStageFacing(stage, facing);
            return;
        }
        this.pendingFacing = facing;
        this.pendingFacingStage = stage;
    }

    public void saveStageFacing(String stage, String facing) {
        switch (stage) {
            case "baby"  -> this.babyFacing = facing;
            case "child" -> this.childFacing = facing;
            case "adult" -> this.adultFacing = facing;
            default -> throw new IllegalArgumentException("알 수 없는 단계예요.");
        }
    }

    /** 지금 단계 그림이 바라보는 쪽. 알이거나 모르면 null */
    public String getCurrentFacing() {
        return switch (this.evolutionStage) {
            case EGG   -> null;
            case BABY  -> babyFacing;
            case CHILD -> childFacing;
            case ADULT -> adultFacing;
        };
    }

    /** 지금 단계 이름 (baby | child | adult). 알이면 null */
    public String currentStageName() {
        return stageName(this.evolutionStage);
    }

    /**
     * 서버가 방금 만들어 S3에 올린 그림을 받아 둔다. 지금 단계의 그림이면 바로 현재 그림으로 삼고(다시 그린 그림 포함),
     * 아직 되지 않은 단계의 그림이면 맡아 두었다가 그 단계가 될 때 쓴다. 다시 그리면 나중 것이 남는다
     */
    public void keepGeneratedImage(String stage, String key) {
        if (stage.equals(stageName(this.evolutionStage))) {
            saveStageImageKey(stage, key);
            return;
        }
        this.pendingImageKey = key;
        this.pendingImageStage = stage;
    }

    // 잉크를 발라 진화한 모습 (InkLook: 스타팅 · 나만의 끄적이). 그림은 위의 "맡아 둔 그림"으로 들어오고, 여기에는 어느 모습인지만 적는다:
    // 앱이 그 모습의 뒷모습 · 큰 그림을 찾고(침공), 완성작이 스케치의 잉크 모습에서 자라게 한다
    @Column(name = "pending_look_id", length = 32)
    private String pendingLookId;
    @Column(name = "child_look_id", length = 32)
    private String childLookId;
    @Column(name = "adult_look_id", length = 32)
    private String adultLookId;

    /** 다음 진화(stage: child · adult)에 잉크를 바른 모습을 입기로 한다. 그 단계가 되는 순간 이 그림이 현재 그림이 된다 */
    public void keepInkLook(String stage, String lookId, String key, String facing) {
        this.pendingImageKey = key;
        this.pendingImageStage = stage;
        this.pendingFacing = isFacing(facing) ? facing : null;
        this.pendingFacingStage = stage;
        this.pendingLookId = lookId;
    }

    /** 잉크 모습을 입지 않기로 한다 (원래 모습으로 자란다). 잉크 모습을 맡아 둔 것이 아니면 아무것도 하지 않는다 */
    public void dropInkLook() {
        if (this.pendingLookId == null) return;
        this.pendingImageKey = null;
        this.pendingImageStage = null;
        this.pendingFacing = null;
        this.pendingFacingStage = null;
        this.pendingLookId = null;
    }

    /** 그 단계(child · adult)에 입고 있는 잉크 모습의 id. 원래 모습이면 null */
    public String lookId(String stage) {
        return "child".equals(stage) ? childLookId : "adult".equals(stage) ? adultLookId : null;
    }

    /** 단계가 바뀐 직후: 이 단계 몫으로 맡아 둔 그림이 있으면 현재 그림으로 삼는다. 맡아 둔 것은 비운다 */
    private void adoptPendingImage() {
        String now = stageName(this.evolutionStage);
        if (this.pendingLookId != null && now != null && now.equals(this.pendingImageStage)) {
            if ("child".equals(now)) this.childLookId = this.pendingLookId;
            else if ("adult".equals(now)) this.adultLookId = this.pendingLookId;
        }
        this.pendingLookId = null;
        if (this.pendingImageKey != null && now != null && now.equals(this.pendingImageStage)) saveStageImageKey(now, this.pendingImageKey);
        this.pendingImageKey = null;
        this.pendingImageStage = null;
        if (now != null && now.equals(this.pendingFacingStage)) saveStageFacing(now, this.pendingFacing);
        this.pendingFacing = null;
        this.pendingFacingStage = null;
    }

    /** S3에 올린 그림의 키를 저장하고, 같은 단계의 base64 원본은 DB에서 지운다 */
    public void saveStageImageKey(String stage, String key) {
        switch (stage) {
            case "baby"  -> { this.babyImageKey = key;  this.babyImageBase64 = null; }
            case "child" -> { this.childImageKey = key; this.childImageBase64 = null; }
            case "adult" -> { this.adultImageKey = key; this.adultImageBase64 = null; }
            case "sketch" -> this.sketchImageKey = key;
            default -> throw new IllegalArgumentException("알 수 없는 단계예요.");
        }
    }

    /** 현재 진화 단계 그림의 S3 키 (없으면 null) */
    // 배틀 기술: 단계마다 한 번, 그 단계 그림을 보고 AI가 정한다 (BattleSkillService). 틀은 앱의 입자 연출 18가지 중 하나
    @Column(name = "skill_template", length = 20)
    private String skillTemplate;
    @Column(name = "skill_name", length = 40)
    private String skillName;
    @Column(name = "skill_colors", length = 40)
    private String skillColors;   // "#rrggbb,#rrggbb,#rrggbb" (주색, 보조색, 밝은 강조색)
    @Column(name = "skill_particle", length = 12)
    private String skillParticle;
    @Column(name = "skill_stage", length = 10)
    private String skillStage;    // 이 기술을 정한 단계. 진화하면 새 모습으로 다시 정한다

    public boolean hasSkillForCurrentStage() {
        return skillTemplate != null && evolutionStage != null && evolutionStage.name().equals(skillStage);
    }

    public void applySkill(String template, String name, String colors, String particle) {
        this.skillTemplate = template;
        this.skillName = name;
        this.skillColors = colors;
        this.skillParticle = particle;
        this.skillStage = evolutionStage == null ? null : evolutionStage.name();
    }

    public String getCurrentImageKey() {
        return switch (this.evolutionStage) {
            case EGG, BABY -> babyImageKey;
            case CHILD     -> childImageKey;
            case ADULT     -> adultImageKey;
        };
    }

    public void saveStageImage(String stage, String imageBase64) {
        switch (stage) {
            case "baby"  -> this.babyImageBase64  = imageBase64;
            case "child" -> this.childImageBase64 = imageBase64;
            case "adult" -> this.adultImageBase64 = imageBase64;
        }
    }

    /** 현재 진화 단계에 해당하는 이미지 반환 */
    public String getCurrentImageBase64() {
        return switch (this.evolutionStage) {
            case EGG, BABY -> babyImageBase64;
            case CHILD     -> childImageBase64;
            case ADULT     -> adultImageBase64;
        };
    }

    /** 배고픔·파워·응가로 떠난 끄적이인가. 완성작 전에만 떠날 수 있다 (완성작은 떠나기 전에 죽은 행에서만 true) */
    public boolean isDead() {
        return this.deadAt != null;
    }

    /** 지금 걸린 디버프 (DebuffRules). 모든 단계에서 계산하고, 알과 떠난 끄적이는 없다 */
    public java.util.List<DebuffRules.Debuff> debuffs() {
        if (isDead() || this.evolutionStage == EvolutionStage.EGG) return java.util.List.of();
        return DebuffRules.of(this.hunger, this.strength, this.poopCount);
    }

    /** 스파링 컨디션 (0~100): 포만감·파워의 평균, 지저분하면 깎인다 */
    public int sparCondition() {
        return DebuffRules.sparCondition(this.hunger, this.strength, this.poopCount);
    }

    /** 포만감이 가득(100)이면 더 먹지 않는다 (잉크를 쓰기 전에 확인한다) */
    public boolean isFull() {
        return this.hunger <= 0;
    }

    public void feed() {
        ensureLevel();
        if (100 - this.hunger >= LevelRules.OVERFEED_AT) { // 배부른데 또 먹으면 살이 찐다
            this.weightDg = this.weightDg + LevelRules.FEED_WEIGHT_DG;
        }
        wakeNow(); // 먹이면 깬다
        addFatigue(FATIGUE_FEED);
        this.hunger = Math.max(0, this.hunger - FEED_AMOUNT);
        this.feedCount++;
        this.lastFedAt = LocalDateTime.now();
        this.hungryStartedAt = null; // 굶주림 해소
    }

    /**
     * 친구가 덤으로 준 고기 · 알약 (2026-12-17): 포만감 · 파워만 오른다. 주인이 먹인 것이 아니라서 깨우지 않고, 살 · 피로 · 먹은 횟수는 그대로다.
     * 받을 수 없으면(알 · 떠남 · 모험 중 · 이미 가득) false
     */
    public boolean receiveTreat(boolean meat) {
        if (isDead() || isAdventuring() || this.evolutionStage == null || this.evolutionStage == EvolutionStage.EGG) return false;
        if (meat) {
            if (this.hunger <= 0) return false;
            this.hunger = Math.max(0, this.hunger - FEED_AMOUNT);
            this.hungryStartedAt = null; // 굶주림 해소
            return true;
        }
        if (this.strength >= 100) return false;
        addStrength(PILL_AMOUNT);
        return true;
    }

    /** 포만감 (0~100). hunger와 같은 값을 뒤집어 본 것이다 */
    public int satiety() {
        return 100 - this.hunger;
    }

    /**
     * 포만감을 채운다 (탑에서 도시락 먹기). 100을 넘지 않는다. 실제로 찬 양을 돌려준다.
     * 집의 먹이기(feed)와 달리 먹은 횟수·무게·피로·잠에는 손대지 않는다
     */
    public int refill(int satiety) {
        int gain = Math.max(0, Math.min(satiety, this.hunger));
        this.hunger -= gain;
        if (this.hunger < 100) this.hungryStartedAt = null; // 굶주림 해소
        return gain;
    }

    /** 완성작(ADULT)이 받는 가호의 이름 (앱에 그대로 보여 준다) */
    public static final String GODDESS_BLESSING_NAME = "여신의 가호";

    /** 여신의 가호: 완성작은 가만히 있어도 포만감이 시간으로 줄지 않는다 (2026-11-18). 탑에서 쓰는 포만감은 그대로 쓴다 */
    public boolean hasGoddessBlessing() {
        // 스타팅 끄적이는 받지 않는다 (2026-12-04): 소화한 만큼 강해지는 아이라 완성작이 되어도 배가 꺼져야 한다 (침공에 맞서는 힘이 여기서 나온다).
        // 나만의 끄적이도 침공을 받으니 같다 (2026-12-07)
        return this.evolutionStage == EvolutionStage.ADULT && !isReadyMade();
    }

    /** 포만감을 쓴다 (탑 맵 통과). 0 아래로 내려가지 않는다. 실제로 쓴 양을 돌려준다 */
    public int spendSatiety(int amount) {
        int spent = Math.max(0, Math.min(amount, satiety()));
        this.hunger += spent;
        return spent;
    }

    public void addStrength(int amount) {
        wakeNow(); // 알약을 먹여도 깬다
        addFatigue(FATIGUE_FEED);
        this.strength = Math.min(100, this.strength + amount);
        if (this.strength > 0) this.strengthEmptySince = null;
    }

    /** 한 판만큼 회복에 고기·알약을 몇 개씩 쓰나 (각각 최대 4개, 가득 찬 쪽은 쓰지 않는다) */
    public record Recovery(int meats, int pills) {
        public int items() { return meats + pills; }
    }

    public static final int RECOVER_MAX_ITEMS = 4;

    public Recovery planRecovery() {
        int meats = 0, pills = 0;
        for (int h = this.hunger; meats < RECOVER_MAX_ITEMS && h > 0; h -= FEED_AMOUNT) meats++;
        for (int s = this.strength; pills < RECOVER_MAX_ITEMS && s < 100; s += PILL_AMOUNT) pills++;
        return new Recovery(meats, pills);
    }

    /** 한 판만큼 회복: 고기·알약을 정해진 개수만큼 한꺼번에 먹인다 (잉크는 서비스가 받는다) */
    public void recover(Recovery plan) {
        for (int i = 0; i < plan.meats(); i++) feed();
        if (plan.pills() > 0) addStrength(PILL_AMOUNT * plan.pills());
    }

    public void consumeForTraining(int hungerCost, int strengthCost) {
        if (this.hunger + hungerCost > 100) {
            throw new IllegalStateException("배가 너무 고파서 트레이닝할 수 없어요.");
        }
        if (this.strength < strengthCost) {
            throw new IllegalStateException("스트렝스가 부족해서 트레이닝할 수 없어요.");
        }
        this.hunger = Math.min(100, this.hunger + hungerCost);
        this.strength = Math.max(0, this.strength - strengthCost);
    }

    public void cleanPoop() {
        this.poopCount = 0;
        this.lastPoopAt = LocalDateTime.now(); // 청소 직후 바로 또 싸지 않도록 간격 재시작
    }

    /**
     * 불 끄기: 언제든 잠든다. 잘 시간 = 피로 ÷ 100 × 7시간 (20분~7시간).
     * 그 시각이 되면 혼자 깨고(applyTime), 불을 켜거나 만지거나 먹이면 바로 깬다 (남은 피로는 그대로).
     */
    public void sleep(LocalDateTime now) {
        if (this.evolutionStage == EvolutionStage.EGG) {
            throw new IllegalStateException("알은 잠을 자지 않아요.");
        }
        if (this.sleeping) return;
        tickFatigue(now);
        this.sleeping = true;
        this.sleptAt = now;
        this.wakeAt = now.plus(sleepLength());
    }

    public void wakeUp() {
        wakeNow();
    }

    private void wakeNow() {
        if (this.sleeping) tickFatigue(LocalDateTime.now());
        this.sleeping = false;
        this.wakeAt = null;
    }

    /** 지금 피로로 잠들면 잘 시간 */
    public Duration sleepLength() {
        long secs = Math.round(fatigue() / 100.0 * SLEEP_MAX.toSeconds());
        return Duration.ofSeconds(Math.max(SLEEP_MIN.toSeconds(), Math.min(SLEEP_MAX.toSeconds(), secs)));
    }

    public double fatigue() {
        return this.fatigue == null ? 0 : this.fatigue;
    }

    public LocalDateTime wakeAt() {
        return this.sleeping ? this.wakeAt : null;
    }

    public void addFatigue(int amount) {
        this.fatigue = Math.min(100, fatigue() + amount);
    }

    /** 지난 시간만큼 피로를 더하거나(깨어 있음) 뺀다(자는 중) */
    private void tickFatigue(LocalDateTime now) {
        if (this.fatigueAt == null || now.isBefore(this.fatigueAt)) { this.fatigueAt = now; return; }
        double hours = Duration.between(this.fatigueAt, now).toSeconds() / 3600.0;
        double next = this.sleeping ? fatigue() - hours * (100.0 / (SLEEP_MAX.toSeconds() / 3600.0))
                : fatigue() + hours * FATIGUE_PER_AWAKE_HOUR;
        this.fatigue = Math.max(0, Math.min(100, next));
        this.fatigueAt = now;
    }

    public void evolve(EvolutionStage nextStage) {
        ensureLevel();
        traceEvolution(nextStage);       // 무엇이든 바꾸기 전에: 이번 진화의 잉크 칸과 스탯을 적어 둔다 (pet_form 기록용. 읽기만 한다)
        // 이번 단계에 친구와 배틀을 잘했으면 진화하며 위력을 더 받는다 (전적은 아래에서 0으로 돌린다)
        if (this.evolutionStage != EvolutionStage.EGG) {
            this.might = this.might + BattleRules.championMightBonus(championTier());
        }
        this.evolutionStage = nextStage;
        adoptPendingImage();
        this.stageStartLevel = this.level; // 진화 가능 구간은 이 레벨부터 다시 센다
        this.evoGauge = 0;
        this.pendingEvoGain = 0;
        markLegendGlow();                // 비우기 전에: 이번 진화에 전설 잉크를 썼으면 반짝이를 켠다
        setInkLoadout(null, null, null); // 대표 잉크는 진화마다 새로 고른다
        this.battleWins = 0;             // 배틀 전적은 단계마다 새로 센다
        this.battleLosses = 0;
    }

    // 이번 요청에서 일어난 진화(부화 포함)의 원재료. DB 에 두지 않는다 — 진화가 칸을 비우기 전에 evolve 가 적고,
    // 같은 요청에서 PetFormRecorder 가 꺼내 pet_form 에 남긴다 (leftBecause 와 같은 방식). 한 요청에 두 번 진화할 수도 있어 목록이다
    @Transient
    @Getter(AccessLevel.NONE)
    private java.util.List<EvolutionTrace> evolutionTraces;

    // 구간 끝을 넘겨 저절로 진화하기 직전에 묻는다 (다음 단계 → 진화해도 되나). DB 에 두지 않는다.
    // 2026-12-12 주인: 진화에는 검은 잉크가 든다. 경험치를 주는 서비스가 끼워 두고(EvolutionInk.gate), 잉크가 모자라 false 면
    // 진화하지 않고 레벨이 구간 끝에서 멈춘다 (경험치는 그대로 쌓인다). 끼워 두지 않으면(개발용 등) 예전처럼 그냥 진화한다
    @Transient
    @Getter(AccessLevel.NONE)
    private java.util.function.Predicate<EvolutionStage> overdueGate;

    public void gateOverdueEvolution(java.util.function.Predicate<EvolutionStage> gate) {
        this.overdueGate = gate;
    }

    /** 구간 끝에서 다음 레벨로 넘어가면 저절로 진화하는데, 물어본 곳이 안 된다고 했다: 레벨을 여기서 멈춘다 */
    private boolean holdsAtZoneEnd() {
        int end = evolutionEndLevel();
        if (this.overdueGate == null || end == 0 || isDead() || this.level < end) return false;
        EvolutionStage next = EvolutionRules.next(this.evolutionStage);
        return next != null && !this.overdueGate.test(next);
    }

    /**
     * 진화 직전 값을 읽어 둔다. 읽기만 하고, 무슨 일이 있어도 진화를 막지 않도록 예외를 삼킨다.
     */
    private void traceEvolution(EvolutionStage nextStage) {
        try {
            EvolutionTrace trace = new EvolutionTrace(
                    this.evolutionStage, nextStage, this.publicId,
                    this.inkMain, this.inkFamily1, this.inkFamily2,
                    this.level, this.exp, this.stageStartLevel, evolutionLevel(), evolutionEndLevel(),
                    isInEvolutionZone(), evolutionEndLevel() > 0 && this.level > evolutionEndLevel(),
                    this.might, this.weightDg, this.strength, satiety(), this.poopCount, this.feedCount, this.faction,
                    legendGlow(), championTier(), wins(), losses());
            if (this.evolutionTraces == null) this.evolutionTraces = new java.util.ArrayList<>();
            this.evolutionTraces.add(trace);
        } catch (RuntimeException ignored) {
            // 기록용 값을 못 읽어도 진화는 그대로 한다
        }
    }

    /** 이번 요청에서 적어 둔 진화 원재료를 꺼낸다 (꺼내면 비운다. 없으면 빈 목록) */
    public java.util.List<EvolutionTrace> takeEvolutionTraces() {
        if (this.evolutionTraces == null || this.evolutionTraces.isEmpty()) return java.util.List.of();
        java.util.List<EvolutionTrace> taken = java.util.List.copyOf(this.evolutionTraces);
        this.evolutionTraces.clear();
        return taken;
    }

    /** 이번 진화에 넣은 잉크(한 칸, 예전 데이터면 첫 계열 칸)가 전설이면 반짝이를 켠다 */
    private void markLegendGlow() {
        String used = inkMain != null ? inkMain : inkFamily1;
        if (used == null) return;
        boolean legend = com.tamagochi.tamagochi.domain.land.LandCatalog.ink(used)
                .map(i -> i.grade() == com.tamagochi.tamagochi.domain.land.LandCatalog.Grade.LEGEND).orElse(false);
        if (legend) this.legendGlow = true;
    }

    /** 알 → 낙서. 알 두드리기는 클라이언트 연출이고, 서버는 단계만 올린다. */
    public void hatch() {
        if (this.evolutionStage != EvolutionStage.EGG) {
            throw new IllegalStateException("알 상태가 아닙니다.");
        }
        this.hatchCount = hatchCount() + 1;
        this.eggSince = null;   // 기다려서 무료로 깨울 조건은 이 알과 함께 끝난다. 다시 알이 되면 그때부터 다시 잰다
        evolve(EvolutionStage.BABY);
    }

    /**
     * 지금까지 알을 깨운 횟수. 열이 생기기 전 행(null)은 지금 단계로 어림한다: 알이면 0번(깨운 적이 있었는지 알 수 없어 없던 것으로 친다),
     * 이미 깨어나 있으면 1번.
     */
    public int hatchCount() {
        if (this.hatchCount != null) return this.hatchCount;
        return this.evolutionStage == EvolutionStage.EGG ? 0 : 1;
    }

    /** 첫 알은 그냥 깨운다. 그다음 알부터 붉은 잉크({@link #HATCH_RED_INK})가 든다 (알이 된 지 오래되면 무료: {@link #hatchFree(LocalDateTime)}) */
    public boolean hatchFree() {
        // 스타팅 끄적이 · 값을 내고 그린 나만의 끄적이의 알은 늘 그냥 깨운다: 그림을 새로 만들지 않으니 받을 값이 없다
        return isReadyMade() || hatchCount() == 0;
    }

    // 알이 된 뒤 이만큼 지나면 붉은 잉크 없이 깨운다 (tamagotchi.free-hatch-after-hours). 응답 DTO(정적 from)에서도 쓰려고 정적으로 둔다
    private static volatile Duration freeHatchAfter = Duration.ofHours(24);

    public static Duration freeHatchAfter() {
        return freeHatchAfter;
    }

    public static void setFreeHatchAfter(Duration after) {
        if (after == null || after.isNegative()) throw new IllegalArgumentException("무료로 깨우기까지의 시간이 올바르지 않습니다.");
        freeHatchAfter = after;
    }

    /**
     * 붉은 잉크가 드는 알이 무료가 되는 때: 알이 된 시각 + {@link #freeHatchAfter()}.
     * 알이 아니거나, 첫 알이라 처음부터 무료거나, 알이 된 시각을 모르면 null.
     */
    public LocalDateTime freeHatchAt() {
        if (this.evolutionStage != EvolutionStage.EGG || isDead() || hatchFree() || this.eggSince == null) return null;
        return this.eggSince.plus(freeHatchAfter);
    }

    /** 알이 된 지 {@link #freeHatchAfter()}가 지나서 이번 알은 붉은 잉크 없이 깨운다 (경계 시각부터 무료) */
    public boolean hatchFreeByWait(LocalDateTime now) {
        LocalDateTime at = freeHatchAt();
        return at != null && !now.isBefore(at);
    }

    /** 지금 이 알을 붉은 잉크 없이 깨울 수 있다: 첫 알이거나, 알이 된 지 오래됐다 */
    public boolean hatchFree(LocalDateTime now) {
        return hatchFree() || hatchFreeByWait(now);
    }

    /**
     * 알이 된 시각이 없는 알 = 이 기능을 배포하기 전부터 알이던 끄적이 (주인 결정 2026-11-30: "이미 알인 애들은 그냥 한 번 새로 그리게").
     * 이미 기다린 것으로 적는다: 알이 된 시각 = now − {@link #freeHatchAfter()} 라서 지금 바로 한 번 무료로 깨운다.
     * 깨우면 비워지고, 다시 알이 되면 그때 시각이 적혀 다시 24시간을 기다린다. 이미 있거나 알이 아니면 그대로 둔다
     */
    public boolean markLegacyEggIfMissing(LocalDateTime now) {
        if (this.evolutionStage != EvolutionStage.EGG || this.eggSince != null || now == null) return false;
        this.eggSince = now.minus(freeHatchAfter);
        return true;
    }

    // ── 레벨 ──

    /** 레벨이 생기기 전 행이면 예전 진화 게이지 진행도로 레벨을 정해 둔다. 한 번 채우면 다시 하지 않는다 */
    private void ensureLevel() {
        if (this.level != null) return;
        int babySpan = LevelRules.zoneSpan(EvolutionStage.BABY);
        int start = switch (this.evolutionStage) {
            case CHILD -> LevelRules.START_LEVEL + babySpan;
            case ADULT -> LevelRules.START_LEVEL + babySpan + LevelRules.zoneSpan(EvolutionStage.CHILD);
            default -> LevelRules.START_LEVEL;
        };
        int max = EvolutionRules.gaugeMax(this.evolutionStage);
        int progress = max > 0 ? LevelRules.zoneSpan(this.evolutionStage) * Math.min(this.evoGauge, max) / max : 0;
        this.level = start + progress;
        this.exp = 0;
        this.stageStartLevel = start;
        this.pendingExp = this.pendingEvoGain * LevelRules.EXP_PER_STAR;
        this.weightDg = LevelRules.START_WEIGHT_DG;
        this.might = LevelRules.mightForLevel(this.level);
    }

    public int wins() { return this.sparWins == null ? 0 : this.sparWins; }
    public int losses() { return this.sparLosses == null ? 0 : this.sparLosses; }

    public int battleWins() { return this.battleWins == null ? 0 : this.battleWins; }
    public int battleLosses() { return this.battleLosses == null ? 0 : this.battleLosses; }

    /** 이번 단계 배틀 전적 등급 (0 없음, 1 챔피언, 2 그랜드 챔피언) */
    public int championTier() { return BattleRules.championTier(battleWins(), battleLosses()); }

    /** 만나서 배틀 한 판의 결과 (1 = 승, -1 = 패, 0 = 무승부는 세지 않는다) */
    public void recordBattle(int result) {
        addFatigue(FATIGUE_BATTLE);
        if (result > 0) this.battleWins = battleWins() + 1;
        else if (result < 0) this.battleLosses = battleLosses() + 1;
    }

    /** 무료 판을 다 쓴 뒤의 배틀은 트레이닝처럼 포만감·파워를 쓴다. 모자라면 이유를, 되면 null */
    public String battleShortage(int cost) {
        if (this.hunger + cost > 100) return "배가 고파서";
        if (this.strength < cost) return "파워가 부족해서";
        return null;
    }

    public int level() { ensureLevel(); return this.level; }
    public int exp() { ensureLevel(); return this.exp; }
    public int expToNext() { return expRequired(level()); }

    /** 이 레벨에서 다음 레벨까지 드는 경험치. 진화 가능 구간은 레벨과 상관없이 고정 */
    private int expRequired(int lv) {
        int at = evolutionLevel();
        return at > 0 && lv >= at ? LevelRules.ZONE_EXP_PER_LEVEL : LevelRules.expToNext(lv);
    }
    public int pendingExp() { ensureLevel(); return this.pendingExp; }
    public int weightDg() { ensureLevel(); return this.weightDg; }
    public int might() { ensureLevel(); return this.might; }

    /** 진화 가능 구간이 시작되는 레벨 (고정: 낙서 6, 스케치 26). 진화할 수 없는 단계(알·완성작)는 0 */
    public int evolutionLevel() {
        return LevelRules.zoneStart(this.evolutionStage);
    }

    /** 진화 가능 구간의 마지막 레벨 (낙서 10, 스케치 30). 이 레벨을 넘기면 저절로 진화한다. 진화할 수 없는 단계는 0 */
    public int evolutionEndLevel() {
        return LevelRules.zoneEnd(this.evolutionStage);
    }

    /** 진화 가능 구간이다: 레벨이 오를 때마다 진화 후보 모습을 받고, 원할 때 진화할 수 있다 */
    public boolean isInEvolutionZone() {
        int at = evolutionLevel();
        return at > 0 && !isDead() && level() >= at;
    }

    /** 트레이닝으로 바로 받은 경험치(승리 보너스 포함)와 그중 승리 보너스 */
    public record TrainingGain(int exp, int winBonus) {
    }

    /**
     * 트레이닝(스파링) 결과를 반영한다. 기본 경험치(이기면 보너스 더)를 바로 받고,
     * 광고를 보면 기본 경험치만큼 더 받을 수 있게 대기시킨다(claimExp). 새 트레이닝을 하면 받지 않은 대기분은 사라진다.
     * 진화 가능 구간에서는 경험치가 줄어든다. 응가가 쌓여 지저분하면 더 줄어든다 (DebuffRules). 위력·무게·승패도 바로 바뀐다.
     */
    public TrainingGain train(int taps, boolean win) {
        ensureLevel();
        int base = DebuffRules.trainingExp(LevelRules.expForTaps(taps, isInEvolutionZone()), this.poopCount);
        int bonus = win ? Math.round(base * BattleRules.WIN_EXP_BONUS_PERCENT / 100f) : 0;
        this.lastTrainedAt = LocalDateTime.now();
        this.might = this.might + LevelRules.MIGHT_PER_TRAINING;
        this.weightDg = Math.max(LevelRules.MIN_WEIGHT_DG, this.weightDg - LevelRules.TRAINING_WEIGHT_DG);
        if (win) this.sparWins = wins() + 1; else this.sparLosses = losses() + 1;
        addExp(base + bonus);
        this.pendingExp = base;
        return new TrainingGain(base + bonus, bonus);
    }

    /** 광장 사냥 한 마리의 비용: 포만감 · 파워 · 피로 하나씩 */
    public static final int HUNT_COST = 1;
    public static final int HUNT_FATIGUE = 1;

    /**
     * 광장에서 몬스터 한 마리를 잡았다. 포만감 · 파워 1씩 쓰고 피로가 1 쌓이며, 경험치를 바로 받는다
     * (진화 가능 구간은 1, 아니면 2, 지저분하면 절반). 위력 · 무게 · 승패 · 대기 경험치는 건드리지 않는다.
     * 받은 경험치를 돌려준다. 못 하는 조건(TrainBlock)은 부르는 쪽이 먼저 확인한다
     */
    public int hunt() {
        return hunt(HUNT_COST);
    }

    /**
     * hunt() 와 같고, 포만감 · 파워는 cost 씩 쓴다 (가벼운 사냥은 몇 마리에 한 번만: EconomyRules.huntCost).
     * cost 가 0이면 포만감 · 파워는 그대로고, 피로 · 경험치 · 마지막 트레이닝 시각은 똑같이 바뀐다
     */
    public int hunt(int cost) {
        ensureLevel();
        int exp = DebuffRules.trainingExp(isInEvolutionZone() ? 1 : 2, this.poopCount);
        consumeForTraining(cost, cost);
        addFatigue(HUNT_FATIGUE);
        this.lastTrainedAt = LocalDateTime.now();
        addExp(exp);
        return exp;
    }

    /** 대기 중인 경험치를 받는다. 오른 레벨 수를 돌려준다 */
    public int claimExp() {
        ensureLevel();
        int before = this.level;
        addExp(this.pendingExp);
        this.pendingExp = 0;
        return this.level - before;
    }

    /**
     * 경험치를 더하고, 넘치면 레벨을 올린다. 진화 가능 구간 끝을 넘기면 저절로 다음 단계로 진화한다.
     * 다만 끼워 둔 물음(gateOverdueEvolution)이 안 된다고 하면(진화 잉크가 모자라다) 구간 끝에서 레벨을 멈추고 경험치만 쌓는다
     */
    public void addExp(int amount) {
        ensureLevel();
        this.exp = this.exp + Math.max(0, amount);
        while (this.exp >= expRequired(this.level)) {
            if (holdsAtZoneEnd()) break;
            this.exp -= expRequired(this.level);
            this.level++;
            this.might = this.might + LevelRules.MIGHT_PER_LEVEL;
            evolveIfOverdue();
        }
    }

    /** 진화 가능 구간 끝(Lv.10·30)을 넘겼는데 아직 진화하지 않았으면 다음 단계로 올린다. 진화했으면 true */
    public boolean evolveIfOverdue() {
        int end = evolutionEndLevel();
        if (end == 0 || isDead() || level() <= end) return false;
        evolve(EvolutionRules.next(this.evolutionStage));
        return true;
    }

    // ── 업데이트 전 앱(진화 게이지 화면)이 읽는 값 ──

    /** 진화 가능 구간까지의 진행도를 예전 게이지 칸 수로 바꾼 값. 구간에 들어서면 가득 */
    public int legacyEvoGauge() {
        int max = EvolutionRules.gaugeMax(this.evolutionStage);
        int at = evolutionLevel();
        if (max == 0 || at == 0) return 0;
        ensureLevel();
        int span = at - this.stageStartLevel;
        if (span <= 0) return max;
        return Math.min(max, max * Math.max(0, level() - this.stageStartLevel) / span);
    }

    public int legacyPendingEvoGain() {
        int pending = pendingExp();
        return pending > 0 ? Math.max(1, pending / LevelRules.EXP_PER_STAR) : 0;
    }

    /** 진화 가능 구간이면 진화할 수 있다. 컨디션 조건은 없다 (2026-11-07) */
    public boolean isEvolutionReady() {
        return isInEvolutionZone();
    }

    /** 진화 가능 구간이면 다음 단계로 올린다. */
    public void evolveIfReady() {
        if (!isInEvolutionZone()) {
            throw new IllegalStateException("Lv." + evolutionLevel() + "부터 진화할 수 있어요.");
        }
        evolve(EvolutionRules.next(this.evolutionStage));
    }

    /**
     * 시간 경과 반영: 포만감·파워 감소, 똥 증가, 사망 판정.
     * 알은 대상이 아니고, 잉크통·모험 중에는 기준 시각만 앞으로 당긴다(소진 없음). 자는 동안에도 멈춘다.
     * 완성작 전(낙서·스케치)에는 포만감/파워가 0인 채 deathAfterEmpty가 지나거나 똥이 maxPoop 이상이면 떠난다.
     * 완성작(ADULT)은 떠나지 않고 디버프만 받는다 (DebuffRules). 디버프는 모든 단계에 걸린다.
     * 완성작은 여신의 가호로 포만감이 시간으로 줄지 않는다 (파워 감소·응가는 그대로. 탑의 포만감 소모도 그대로).
     */
    public void applyTime(LocalDateTime now, VitalsRule rule) {
        if (isDead() || this.evolutionStage == EvolutionStage.EGG) return;

        absorbDowntime(now, rule);

        if (this.sleeping) {
            LocalDateTime until = this.wakeAt != null && this.wakeAt.isBefore(now) ? this.wakeAt : now;
            tickFatigue(until);
            this.lastHungerTickAt = until;
            this.lastStrengthTickAt = until;
            this.lastPoopAt = until;
            if (until.isBefore(now)) { this.sleeping = false; this.wakeAt = null; } // 혼자 깼다. 깬 뒤 시간은 아래에서 평소대로
        }
        tickFatigue(now);

        if (isBathing() || isAdventuring()) {
            this.lastHungerTickAt = now;
            this.lastStrengthTickAt = now;
            this.lastPoopAt = now;
        } else if (this.sleeping) {
            // 방에서 자는 동안은 배도 안 고프고 응가도 안 한다
            this.lastHungerTickAt = now;
            this.lastStrengthTickAt = now;
            this.lastPoopAt = now;
        } else {
            if (hasGoddessBlessing()) {
                // 여신의 가호: 포만감이 시간으로 줄지 않는다. 기준 시각만 당겨 두어 나중에 한꺼번에 깎이지 않게 한다 (자는 동안과 같다)
                this.lastHungerTickAt = now;
            } else {
                decayHunger(now, rule.satietyMinutesPerPoint());
            }
            decayStrength(now, rule.strengthMinutesPerPoint());
            growPoop(now, rule);
        }
        syncEmptyMarkers(now);
        tickSick(now);
        checkDeath(now, rule);
        this.lastVitalsTickAt = now;
    }

    /**
     * 서버가 꺼져 있던 시간은 다마고치에게 흐르지 않은 것으로 본다.
     * 틱 간격이 maxTickGap을 넘으면 모든 기준 시각과 사망 타이머를 그 간격만큼 뒤로 민다.
     * (재시작 직후 밀린 시간이 한꺼번에 반영되어 죽는 일을 막는다)
     */
    private void absorbDowntime(LocalDateTime now, VitalsRule rule) {
        if (this.lastVitalsTickAt == null) return;
        Duration gap = Duration.between(this.lastVitalsTickAt, now);
        if (gap.compareTo(rule.maxTickGap()) <= 0) return;

        this.lastHungerTickAt = shift(this.lastHungerTickAt, gap);
        this.lastStrengthTickAt = shift(this.lastStrengthTickAt, gap);
        this.lastPoopAt = shift(this.lastPoopAt, gap);
        this.hungryStartedAt = shift(this.hungryStartedAt, gap);
        this.strengthEmptySince = shift(this.strengthEmptySince, gap);
    }

    private static LocalDateTime shift(LocalDateTime t, Duration d) {
        return t == null ? null : t.plus(d);
    }

    private void decayHunger(LocalDateTime now, int minutesPerPoint) {
        if (this.lastHungerTickAt == null) {
            this.lastHungerTickAt = now;
            return;
        }
        long points = Duration.between(this.lastHungerTickAt, now).toMinutes() / minutesPerPoint;
        if (points <= 0) return;
        this.lastHungerTickAt = this.lastHungerTickAt.plusMinutes(points * minutesPerPoint);
        int before = this.hunger;
        this.hunger = (int) Math.min(100, this.hunger + points);
        this.digested = digested() + (this.hunger - before);   // 줄어든 포만감만큼 소화했다 (배가 비어 있던 시간은 쌓이지 않는다)
    }

    private void decayStrength(LocalDateTime now, int minutesPerPoint) {
        if (this.lastStrengthTickAt == null) {
            this.lastStrengthTickAt = now;
            return;
        }
        long points = Duration.between(this.lastStrengthTickAt, now).toMinutes() / minutesPerPoint;
        if (points <= 0) return;
        this.lastStrengthTickAt = this.lastStrengthTickAt.plusMinutes(points * minutesPerPoint);
        this.strength = (int) Math.max(0, this.strength - points);
    }

    private void growPoop(LocalDateTime now, VitalsRule rule) {
        if (this.lastPoopAt == null) {
            this.lastPoopAt = now;
            return;
        }
        long count = Duration.between(this.lastPoopAt, now).toMinutes() / rule.poopIntervalMinutes();
        if (count <= 0) return;
        this.lastPoopAt = this.lastPoopAt.plusMinutes(count * rule.poopIntervalMinutes());
        this.poopCount = (int) Math.min(rule.maxPoop(), this.poopCount + count);
    }

    /** 0 상태가 시작된 시각을 기록/해제 */
    private void syncEmptyMarkers(LocalDateTime now) {
        if (this.hunger >= 100) {
            if (this.hungryStartedAt == null) this.hungryStartedAt = now;
        } else {
            this.hungryStartedAt = null;
        }
        if (this.strength <= 0) {
            if (this.strengthEmptySince == null) this.strengthEmptySince = now;
        } else {
            this.strengthEmptySince = null;
        }
    }

    /**
     * 이대로 두면 떠나기까지 남은 시간 (굶주림·파워 0·응가 중 가장 빠른 것). checkDeath와 같은 규칙으로 센다.
     * 떠날 일이 없는 상태면 null: 완성작·알·이미 떠남, 그리고 시간이 멈춰 있는 동안(자는 중·잉크통·모험)
     */
    public Duration lifeLeft(LocalDateTime now, VitalsRule rule) {
        LifeEnd end = lifeEnd(now, rule);
        return end == null ? null : end.left();
    }

    /** 이대로 두면 떠나게 되는 까닭 */
    public enum LeaveCause { STARVE, EXHAUST, POOP }

    /** 떠나기까지 남은 시간과 그 까닭 */
    public record LifeEnd(Duration left, LeaveCause cause) {
    }

    /** lifeLeft와 같되 까닭(가장 빨리 닥치는 것)까지 알려 준다. 알림을 까닭에 맞는 문구로 보낼 때 쓴다 */
    public LifeEnd lifeEnd(LocalDateTime now, VitalsRule rule) {
        if (isDead() || this.evolutionStage == EvolutionStage.EGG || this.evolutionStage == EvolutionStage.ADULT) return null;
        if (this.sleeping || isBathing() || isAdventuring()) return null;
        Duration starve = this.hungryStartedAt != null
                ? Duration.between(now, this.hungryStartedAt.plus(rule.deathAfterEmpty()))
                : Duration.ofMinutes((long) Math.max(0, 100 - this.hunger) * rule.satietyMinutesPerPoint()).plus(rule.deathAfterEmpty());
        Duration exhaust = this.strengthEmptySince != null
                ? Duration.between(now, this.strengthEmptySince.plus(rule.deathAfterEmpty()))
                : Duration.ofMinutes((long) Math.max(0, this.strength) * rule.strengthMinutesPerPoint()).plus(rule.deathAfterEmpty());
        long poopsLeft = Math.max(0, rule.maxPoop() - this.poopCount);
        Duration poop = this.lastPoopAt != null
                ? Duration.between(now, this.lastPoopAt.plusMinutes(poopsLeft * rule.poopIntervalMinutes()))
                : Duration.ofMinutes(poopsLeft * rule.poopIntervalMinutes());
        Duration left = starve;
        LeaveCause cause = LeaveCause.STARVE;
        if (exhaust.compareTo(left) < 0) { left = exhaust; cause = LeaveCause.EXHAUST; }
        if (poop.compareTo(left) < 0) { left = poop; cause = LeaveCause.POOP; }
        return new LifeEnd(left.isNegative() ? Duration.ZERO : left, cause);
    }

    /**
     * 완성작 전(낙서·스케치)에만 떠난다. 완성작(ADULT)은 판정하지 않는다:
     * 진화하기 전부터 굶주림·파워 0 타이머가 돌고 있었어도 완성작이 된 뒤에는 무시한다.
     */
    private void checkDeath(LocalDateTime now, VitalsRule rule) {
        if (this.evolutionStage == EvolutionStage.ADULT) return;
        LocalDateTime limit = now.minus(rule.deathAfterEmpty());
        boolean starved = this.hungryStartedAt != null && !this.hungryStartedAt.isAfter(limit);
        boolean exhausted = this.strengthEmptySince != null && !this.strengthEmptySince.isAfter(limit);
        boolean poopFull = this.poopCount >= rule.maxPoop();
        if (starved || exhausted || poopFull) {
            this.deadAt = now;
            java.util.EnumSet<LeaveCause> why = java.util.EnumSet.noneOf(LeaveCause.class);
            if (starved) why.add(LeaveCause.STARVE);
            if (exhausted) why.add(LeaveCause.EXHAUST);
            if (poopFull) why.add(LeaveCause.POOP);
            this.leftBecause = why;
        }
    }

    // 방금 떠난 까닭: 위 checkDeath 가 떠남을 판정한 그 조건들 (한 번에 둘 이상일 수 있다). DB 에 두지 않는다 —
    // 떠난 그 틱에 스케줄러가 읽어 사건 기록(pet_event)에 남긴다. 떠난 뒤 다시 읽은 끄적이에게는 비어 있다
    @Transient
    @Getter(AccessLevel.NONE)
    private java.util.Set<LeaveCause> leftBecause;

    /** 이번에 applyTime 으로 떠났다면 그 까닭 (떠나지 않았거나 예전에 떠난 끄적이는 빈 집합) */
    public java.util.Set<LeaveCause> leftBecause() {
        return this.leftBecause == null ? java.util.Set.of() : java.util.Collections.unmodifiableSet(this.leftBecause);
    }

    /**
     * 탈퇴: 이름과 그림(올린 그림의 키 · DB 에 남은 그림 · 그린 원본 · 미리 만든 그림 · 보강 기록)을 지우고 떠난 끄적이로 둔다.
     * 행은 남긴다 (다른 기록이 이 번호를 가리킨다). S3 의 파일은 UserWithdrawalService 가 지운다
     */
    public void eraseForWithdrawal() {
        this.name = DEFAULT_NAME;
        this.status = PetStatus.GONE;
        this.babyImageBase64 = null;
        this.childImageBase64 = null;
        this.adultImageBase64 = null;
        this.babyImageKey = null;
        this.childImageKey = null;
        this.adultImageKey = null;
        this.sketchImageKey = null;
        this.pendingImageKey = null;
        this.pendingImageStage = null;
        this.retouchJson = null;
        this.ownDoodleId = null;
    }

    /** 되사 온 아이의 진화 값: 원래 값의 이만큼(%)만 받는다 (임시값) */
    public static final int CHEAP_EVOLVE_PERCENT = 20;

    /** 되사 온 아이로 표시한다: reached(잡혀갈 때의 단계)까지의 진화 값이 싸진다. 낙서에서 잡혀갔으면 아낄 것이 없다 */
    public void cheapEvolveUpTo(EvolutionStage reached) {
        this.cheapEvolveUpto = reached == EvolutionStage.CHILD || reached == EvolutionStage.ADULT ? reached.name() : null;
    }

    /** next 로 진화하는 데 드는 검은 잉크: 되사 온 아이는 닿았던 단계까지 싸다 */
    public int evolveInk(EvolutionStage next) {
        int price = EvolutionRules.evolveInk(next);
        if (price <= 0 || this.cheapEvolveUpto == null || next == null) return price;
        EvolutionStage upto;
        try { upto = EvolutionStage.valueOf(this.cheapEvolveUpto); } catch (IllegalArgumentException e) { return price; }
        return next.ordinal() <= upto.ordinal() ? Math.max(1, price * CHEAP_EVOLVE_PERCENT / 100) : price;
    }

    /** 달래서 데려오는 데 드는 날 수 (하루 한 번씩. 광고를 보면 바로) */
    public static final int SOOTHE_DAYS = 3;

    public int soothes() {
        return this.sootheCount == null ? 0 : this.sootheCount;
    }

    /**
     * 삐져서 나간 끄적이를 달랜다 (2026-12-17 주인: "밥을 안 줘서 끄적이가 삐져서 집을 떠났다 … 삐짐이 풀리면 다시 키울 수도 있으면").
     * 떠난 끄적이는 사라지지 않고 마을에 있다: 하루에 한 번 달랠 수 있고, SOOTHE_DAYS 번 달래면 돌아온다 (같은 날 또 달래도 늘지 않는다).
     */
    public int soothe(java.time.LocalDate today) {
        if (!isDead()) throw new IllegalStateException("삐진 끄적이가 없어요.");
        if (!today.equals(this.soothedOn)) {
            this.sootheCount = soothes() + 1;
            this.soothedOn = today;
        }
        return soothes();
    }

    /** 다 달랬나 */
    public boolean soothed() {
        return soothes() >= SOOTHE_DAYS;
    }

    /**
     * 삐진 끄적이가 돌아온다: 떠나기 전 그대로(이름 · 단계 · 레벨 · 그림)이고, 배 · 파워는 반쯤 채워지고 응가는 치워져 있다.
     * 떠난 때의 굶은 시각 · 응가가 남아 있으면 돌아오자마자 또 떠나므로 시각들을 지금으로 다시 잡는다.
     */
    public void comeBack(LocalDateTime now) {
        if (!isDead()) throw new IllegalStateException("삐진 끄적이가 없어요.");
        this.deadAt = null;
        this.hunger = INITIAL_HUNGER;
        this.strength = INITIAL_STRENGTH;
        this.poopCount = 0;
        this.lastPoopAt = now;
        this.hungryStartedAt = null;
        this.strengthEmptySince = null;
        this.lastHungerTickAt = now;
        this.lastStrengthTickAt = now;
        this.lastVitalsTickAt = now;
        this.sleeping = false;
        this.sootheCount = null;
        this.soothedOn = null;
    }

    public void reset() {
        reset(LocalDateTime.now());
    }

    /** now: 알이 된 시각으로 적는다 (서버 시계). 무료로 깨우기까지의 시간은 여기서부터 다시 잰다 */
    public void reset(LocalDateTime now) {
        // 새로 그린 그림은 새 끄적이다: 밖으로 보이는 ID와 이름을 새로 받는다 (예전 그림 경로와 섞이지 않게)
        this.publicId = newPublicId();
        this.name = DEFAULT_NAME;
        this.status = PetStatus.ACTIVE;
        this.hatchCount = hatchCount();   // 단계를 알로 돌리기 전에 적어 둔다 (옛 행은 지금 단계로 어림한다)
        this.evolutionStage = EvolutionStage.EGG;
        this.eggSince = now;
        this.pendingImageKey = null;   // 지난 그림으로 만들어 둔 것은 새 끄적이에게 넘기지 않는다
        this.pendingImageStage = null;
        this.hunger = 50;
        this.strength = INITIAL_STRENGTH;
        this.poopCount = 0;
        this.feedCount = 0;
        this.evoGauge = 0;
        this.pendingEvoGain = 0;
        this.level = LevelRules.START_LEVEL;
        this.exp = 0;
        this.stageStartLevel = LevelRules.START_LEVEL;
        this.pendingExp = 0;
        this.weightDg = LevelRules.START_WEIGHT_DG;
        this.might = 0;
        this.sparWins = 0;
        this.sparLosses = 0;
        this.battleWins = 0;
        this.battleLosses = 0;
        this.lastFedAt = null;
        this.lastPoopAt = null;
        this.hungryStartedAt = null;
        this.strengthEmptySince = null;
        this.lastHungerTickAt = null;
        this.lastStrengthTickAt = null;
        this.lastVitalsTickAt = null;
        this.sootheCount = null;   // 달래던 것도 처음부터
        this.cheapEvolveUpto = null;   // 되사 온 아이의 진화 할인도 새 끄적이에게는 없다
        this.soothedOn = null;
        this.deadAt = null;
        this.leftBecause = null;
        this.sleeping = false;
        this.sleepImageMask = 0;
        this.sleepImageRedoMask = 0;
        this.sleepImageInkPaid = null;
        this.bathing = false;
        this.adventuring = false;
        setInkLoadout(null, null, null);
        this.sleptAt = null;
        this.fatigue = null;
        this.fatigueAt = null;
        this.wakeAt = null;
        this.sleepyStartHour = randomSleepyStartHour(); // 새 끄적이마다 졸린 시간이 다르다
        // 이전 캐릭터 이미지는 새 그림으로 교체되므로 비운다
        this.babyImageBase64 = null;
        this.childImageBase64 = null;
        this.adultImageBase64 = null;
        // S3의 예전 그림은 지우지 않는다 (공개 ID가 바뀌어 새 그림과 섞이지 않는다)
        this.babyImageKey = null;
        this.childImageKey = null;
        this.adultImageKey = null;
        this.sketchImageKey = null;
        this.digested = 0;
        this.sickSince = null;
        this.mendSince = null;
        this.starterId = null;   // 새 알은 다시 정한다 (같은 스타팅으로 다시 시작해도 앱이 새로 알려 준다)
        this.pendingLookId = null;   // 잉크 모습도 새 끄적이의 것이 아니다 (그려 둔 모습은 InkLook 에 그대로 있다)
        this.childLookId = null;
        this.adultLookId = null;
        this.ownDoodleId = null; // 나만의 끄적이도 다시 데려와야 한다 (그림은 보관함 OwnDoodle 에 그대로 있다)
        this.retouchJson = null;
        this.babyFacing = null;
        this.childFacing = null;
        this.adultFacing = null;
        this.pendingFacing = null;
        this.pendingFacingStage = null;
    }
}
