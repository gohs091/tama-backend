package com.tamagochi.tamagochi.domain.tamagotchi;

import com.tamagochi.tamagochi.domain.user.User;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.concurrent.ThreadLocalRandom;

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
    public static final int FEED_AMOUNT = 3;
    public static final int PILL_AMOUNT = 3;
    public static final String DEFAULT_NAME = "끄적이";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false)
    private String name;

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
    private int hunger;

    @Column(nullable = false)
    private int strength;

    @Column(nullable = false)
    private int poopCount;

    @Column(nullable = false)
    private int feedCount;

    @Column(nullable = false, columnDefinition = "integer default 0")
    private int evoGauge;

    @Column(nullable = false, columnDefinition = "integer default 0")
    private int pendingEvoGain;

    @Column(name = "level")
    private Integer level;
    @Column(name = "exp")
    private Integer exp;
    @Column(name = "stage_start_level")
    private Integer stageStartLevel;
    @Column(name = "pending_exp")
    private Integer pendingExp;

    public static final int HATCH_RED_INK = 1;
    @Column(name = "hatch_count")
    private Integer hatchCount;
    @Column(name = "egg_since")
    private LocalDateTime eggSince;
    @Column(name = "weight_dg")
    private Integer weightDg;
    @Column(name = "might")
    private Integer might;
    @Column(name = "spar_wins")
    private Integer sparWins;
    @Column(name = "spar_losses")
    private Integer sparLosses;

    @Column(name = "battle_wins")
    private Integer battleWins;
    @Column(name = "battle_losses")
    private Integer battleLosses;

    private LocalDateTime lastFedAt;
    private LocalDateTime lastPoopAt;
    private LocalDateTime hungryStartedAt;
    private LocalDateTime strengthEmptySince;
    private LocalDateTime lastHungerTickAt;
    private LocalDateTime lastStrengthTickAt;
    private LocalDateTime deadAt;
    private LocalDateTime lastVitalsTickAt;

    @Column(name = "cheap_evolve_upto", length = 10)
    private String cheapEvolveUpto;

    @Column(name = "soothe_count")
    private Integer sootheCount;
    @Column(name = "soothed_on")
    private java.time.LocalDate soothedOn;
    private LocalDateTime sleptAt;

    @Column(nullable = false)
    private boolean sleeping;

    @Column(name = "last_trained_at")
    private LocalDateTime lastTrainedAt;

    public void markTrainingBaseline(LocalDateTime now) {
        if (this.lastTrainedAt == null) this.lastTrainedAt = now;
    }

    @Column(name = "sleep_image_mask")
    private Integer sleepImageMask;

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

    @Column(name = "sleep_image_ink_paid")
    private Boolean sleepImageInkPaid;

    public boolean isSleepImagePaidByInk() {
        return this.sleepImageInkPaid == null ? isSleepImageUnlocked() : this.sleepImageInkPaid;
    }

    public void markSleepImageByMember() {
        if (!isSleepImagePaidByInk()) this.sleepImageInkPaid = false;
    }

    public void revokeMemberSleepImages() {
        if (isSleepImagePaidByInk()) return;
        this.sleepImageMask = 0;
        this.sleepImageRedoMask = 0;
    }

    public boolean hasSleepImage(EvolutionStage stage) {
        return this.sleepImageMask != null && (this.sleepImageMask & sleepBit(stage)) != 0;
    }

    public void markSleepImage(EvolutionStage stage) {
        this.sleepImageMask = (this.sleepImageMask == null ? 0 : this.sleepImageMask) | sleepBit(stage);
    }

    public void clearSleepImage(EvolutionStage stage) {
        this.sleepImageMask = (this.sleepImageMask == null ? 0 : this.sleepImageMask) & ~sleepBit(stage);
    }

    public boolean hasSleepImageRedo(EvolutionStage stage) {
        return this.sleepImageRedoMask != null && (this.sleepImageRedoMask & sleepBit(stage)) != 0;
    }

    public void markSleepImageRedo(EvolutionStage stage) {
        this.sleepImageRedoMask = (this.sleepImageRedoMask == null ? 0 : this.sleepImageRedoMask) | sleepBit(stage);
    }

    public void clearSleepImageRedo(EvolutionStage stage) {
        this.sleepImageRedoMask = (this.sleepImageRedoMask == null ? 0 : this.sleepImageRedoMask) & ~sleepBit(stage);
    }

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

    public static final int[] SLEEPY_START_HOURS = {21, 22, 23, 0, 1};

    public static final double FATIGUE_PER_AWAKE_HOUR = 4;
    public static final int FATIGUE_TRAINING = 10;
    public static final int FATIGUE_BATTLE = 10;
    public static final int FATIGUE_FEED = 1;
    public static final Duration SLEEP_MAX = Duration.ofHours(7);
    public static final Duration SLEEP_MIN = Duration.ofMinutes(20);
    public static final int SLEEPY_FATIGUE = 70;
    @Column(name = "fatigue")
    private Double fatigue;
    @Column(name = "fatigue_at")
    private LocalDateTime fatigueAt;
    @Column(name = "wake_at")
    private LocalDateTime wakeAt;
    @Column(name = "sleepy_start_hour")
    private Integer sleepyStartHour;

    public int sleepyStartHour() {
        if (this.sleepyStartHour != null) return this.sleepyStartHour;
        long seed = this.id == null ? 0 : this.id;
        return SLEEPY_START_HOURS[(int) Math.floorMod(seed, (long) SLEEPY_START_HOURS.length)];
    }

    public boolean isSleepy(LocalDateTime now) {
        return !this.sleeping && !isDead() && this.evolutionStage != EvolutionStage.EGG && fatigue() >= SLEEPY_FATIGUE;
    }

    public static int randomSleepyStartHour() {
        return SLEEPY_START_HOURS[ThreadLocalRandom.current().nextInt(SLEEPY_START_HOURS.length)];
    }

    @Column(name = "bathing")
    private Boolean bathing;

    public boolean isBathing() {
        return Boolean.TRUE.equals(this.bathing);
    }

    public void setBathing(boolean bathing) {
        this.bathing = bathing;
    }

    @Column(name = "adventuring")
    private Boolean adventuring;

    public boolean isAdventuring() {
        return Boolean.TRUE.equals(this.adventuring);
    }

    public void setAdventuring(boolean adventuring) {
        this.adventuring = adventuring;
    }

    @Column(name = "ink_main", length = 40)
    private String inkMain;
    @Column(name = "ink_family1", length = 40)
    private String inkFamily1;
    @Column(name = "ink_family2", length = 40)
    private String inkFamily2;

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

    public static final int REDRAWS_PER_DAY = 2;
    @Column(name = "redraw_date")
    private LocalDate redrawDate;
    @Column(name = "redraw_count")
    private Integer redrawCount;

    @Column(name = "candidate_redraw_date")
    private LocalDate candidateRedrawDate;
    @Column(name = "candidate_redraw_count")
    private Integer candidateRedrawCount;

    public int redrawsLeft(LocalDate today) {
        int used = today.equals(this.redrawDate) && this.redrawCount != null ? this.redrawCount : 0;
        return Math.max(0, REDRAWS_PER_DAY - used);
    }

    public void redraw(LocalDate today) {
        redraw(today, LocalDateTime.now());
    }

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

    @Column(name = "starter_id", length = 20)
    private String starterId;

    @Column(name = "own_doodle_id", length = 32)
    private String ownDoodleId;

    @Column(name = "digested")
    private Integer digested;

    @Column(name = "sick_since")
    private LocalDateTime sickSince;
    @Column(name = "mend_since")
    private LocalDateTime mendSince;

    public int digested() {
        return this.digested == null ? 0 : this.digested;
    }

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

    public void devCondition(Integer digested, Integer strength, LocalDateTime now) {
        tickSick(now);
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

    public boolean notYetShown() {
        if (isStarter() || this.evolutionStage == null || this.evolutionStage == EvolutionStage.EGG) return false;
        if (this.evolutionStage == EvolutionStage.BABY) return true;
        String key = getCurrentImageKey();
        return isOwnDoodle() && (key == null || key.isBlank());
    }

    public boolean isReadyMade() {
        return isStarter() || isOwnDoodle();
    }

    public void adoptOwnDoodle(com.tamagochi.tamagochi.domain.owndoodle.OwnDoodle d) {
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

    @Column(name = "baby_image_key", length = 200)
    private String babyImageKey;

    @Column(name = "child_image_key", length = 200)
    private String childImageKey;

    @Column(name = "adult_image_key", length = 200)
    private String adultImageKey;

    @Column(name = "sketch_image_key", length = 200)
    private String sketchImageKey;

    @Column(name = "pending_image_key", length = 200)
    private String pendingImageKey;
    @Column(name = "pending_image_stage", length = 10)
    private String pendingImageStage;

    @Column(name = "retouch_json", columnDefinition = "TEXT")
    private String retouchJson;

    public void saveRetouchJson(String json) {
        this.retouchJson = json;
    }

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

    @Column(name = "baby_facing", length = 5)
    private String babyFacing;
    @Column(name = "child_facing", length = 5)
    private String childFacing;
    @Column(name = "adult_facing", length = 5)
    private String adultFacing;
    @Column(name = "pending_facing", length = 5)
    private String pendingFacing;
    @Column(name = "pending_facing_stage", length = 10)
    private String pendingFacingStage;

    public static boolean isFacing(String facing) {
        return "left".equals(facing) || "right".equals(facing) || "front".equals(facing);
    }

    public void keepGeneratedFacing(String stage, String facing) {
        if (!isFacing(facing)) facing = null;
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

    public String getCurrentFacing() {
        return switch (this.evolutionStage) {
            case EGG   -> null;
            case BABY  -> babyFacing;
            case CHILD -> childFacing;
            case ADULT -> adultFacing;
        };
    }

    public String currentStageName() {
        return stageName(this.evolutionStage);
    }

    public void keepGeneratedImage(String stage, String key) {
        if (stage.equals(stageName(this.evolutionStage))) {
            saveStageImageKey(stage, key);
            return;
        }
        this.pendingImageKey = key;
        this.pendingImageStage = stage;
    }

    @Column(name = "pending_look_id", length = 32)
    private String pendingLookId;
    @Column(name = "child_look_id", length = 32)
    private String childLookId;
    @Column(name = "adult_look_id", length = 32)
    private String adultLookId;

    public void keepInkLook(String stage, String lookId, String key, String facing) {
        this.pendingImageKey = key;
        this.pendingImageStage = stage;
        this.pendingFacing = isFacing(facing) ? facing : null;
        this.pendingFacingStage = stage;
        this.pendingLookId = lookId;
    }

    public void dropInkLook() {
        if (this.pendingLookId == null) return;
        this.pendingImageKey = null;
        this.pendingImageStage = null;
        this.pendingFacing = null;
        this.pendingFacingStage = null;
        this.pendingLookId = null;
    }

    public String lookId(String stage) {
        return "child".equals(stage) ? childLookId : "adult".equals(stage) ? adultLookId : null;
    }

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

    public void saveStageImageKey(String stage, String key) {
        switch (stage) {
            case "baby"  -> { this.babyImageKey = key;  this.babyImageBase64 = null; }
            case "child" -> { this.childImageKey = key; this.childImageBase64 = null; }
            case "adult" -> { this.adultImageKey = key; this.adultImageBase64 = null; }
            case "sketch" -> this.sketchImageKey = key;
            default -> throw new IllegalArgumentException("알 수 없는 단계예요.");
        }
    }

    @Column(name = "skill_template", length = 20)
    private String skillTemplate;
    @Column(name = "skill_name", length = 40)
    private String skillName;
    @Column(name = "skill_colors", length = 40)
    private String skillColors;
    @Column(name = "skill_particle", length = 12)
    private String skillParticle;
    @Column(name = "skill_stage", length = 10)
    private String skillStage;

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

    public String getCurrentImageBase64() {
        return switch (this.evolutionStage) {
            case EGG, BABY -> babyImageBase64;
            case CHILD     -> childImageBase64;
            case ADULT     -> adultImageBase64;
        };
    }

    public boolean isDead() {
        return this.deadAt != null;
    }

    public java.util.List<DebuffRules.Debuff> debuffs() {
        if (isDead() || this.evolutionStage == EvolutionStage.EGG) return java.util.List.of();
        return DebuffRules.of(this.hunger, this.strength, this.poopCount);
    }

    public int sparCondition() {
        return DebuffRules.sparCondition(this.hunger, this.strength, this.poopCount);
    }

    public boolean isFull() {
        return this.hunger <= 0;
    }

    public void feed() {
        ensureLevel();
        if (100 - this.hunger >= LevelRules.OVERFEED_AT) {
            this.weightDg = this.weightDg + LevelRules.FEED_WEIGHT_DG;
        }
        wakeNow();
        addFatigue(FATIGUE_FEED);
        this.hunger = Math.max(0, this.hunger - FEED_AMOUNT);
        this.feedCount++;
        this.lastFedAt = LocalDateTime.now();
        this.hungryStartedAt = null;
    }

    public boolean receiveTreat(boolean meat) {
        if (isDead() || isAdventuring() || this.evolutionStage == null || this.evolutionStage == EvolutionStage.EGG) return false;
        if (meat) {
            if (this.hunger <= 0) return false;
            this.hunger = Math.max(0, this.hunger - FEED_AMOUNT);
            this.hungryStartedAt = null;
            return true;
        }
        if (this.strength >= 100) return false;
        addStrength(PILL_AMOUNT);
        return true;
    }

    public int satiety() {
        return 100 - this.hunger;
    }

    public int refill(int satiety) {
        int gain = Math.max(0, Math.min(satiety, this.hunger));
        this.hunger -= gain;
        if (this.hunger < 100) this.hungryStartedAt = null;
        return gain;
    }

    public static final String GODDESS_BLESSING_NAME = "여신의 가호";

    public boolean hasGoddessBlessing() {
        return this.evolutionStage == EvolutionStage.ADULT && !isReadyMade();
    }

    public int spendSatiety(int amount) {
        int spent = Math.max(0, Math.min(amount, satiety()));
        this.hunger += spent;
        return spent;
    }

    public void addStrength(int amount) {
        wakeNow();
        addFatigue(FATIGUE_FEED);
        this.strength = Math.min(100, this.strength + amount);
        if (this.strength > 0) this.strengthEmptySince = null;
    }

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
        this.lastPoopAt = LocalDateTime.now();
    }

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
        traceEvolution(nextStage);
        if (this.evolutionStage != EvolutionStage.EGG) {
            this.might = this.might + BattleRules.championMightBonus(championTier());
        }
        this.evolutionStage = nextStage;
        adoptPendingImage();
        this.stageStartLevel = this.level;
        this.evoGauge = 0;
        this.pendingEvoGain = 0;
        markLegendGlow();
        setInkLoadout(null, null, null);
        this.battleWins = 0;
        this.battleLosses = 0;
    }

    @Transient
    @Getter(AccessLevel.NONE)
    private java.util.List<EvolutionTrace> evolutionTraces;

    @Transient
    @Getter(AccessLevel.NONE)
    private java.util.function.Predicate<EvolutionStage> overdueGate;

    public void gateOverdueEvolution(java.util.function.Predicate<EvolutionStage> gate) {
        this.overdueGate = gate;
    }

    private boolean holdsAtZoneEnd() {
        int end = evolutionEndLevel();
        if (this.overdueGate == null || end == 0 || isDead() || this.level < end) return false;
        EvolutionStage next = EvolutionRules.next(this.evolutionStage);
        return next != null && !this.overdueGate.test(next);
    }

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
        }
    }

    public java.util.List<EvolutionTrace> takeEvolutionTraces() {
        if (this.evolutionTraces == null || this.evolutionTraces.isEmpty()) return java.util.List.of();
        java.util.List<EvolutionTrace> taken = java.util.List.copyOf(this.evolutionTraces);
        this.evolutionTraces.clear();
        return taken;
    }

    private void markLegendGlow() {
        String used = inkMain != null ? inkMain : inkFamily1;
        if (used == null) return;
        boolean legend = com.tamagochi.tamagochi.domain.land.LandCatalog.ink(used)
                .map(i -> i.grade() == com.tamagochi.tamagochi.domain.land.LandCatalog.Grade.LEGEND).orElse(false);
        if (legend) this.legendGlow = true;
    }

    public void hatch() {
        if (this.evolutionStage != EvolutionStage.EGG) {
            throw new IllegalStateException("알 상태가 아닙니다.");
        }
        this.hatchCount = hatchCount() + 1;
        this.eggSince = null;
        evolve(EvolutionStage.BABY);
    }

    public int hatchCount() {
        if (this.hatchCount != null) return this.hatchCount;
        return this.evolutionStage == EvolutionStage.EGG ? 0 : 1;
    }

    public boolean hatchFree() {
        return isReadyMade() || hatchCount() == 0;
    }

    private static volatile Duration freeHatchAfter = Duration.ofHours(24);

    public static Duration freeHatchAfter() {
        return freeHatchAfter;
    }

    public static void setFreeHatchAfter(Duration after) {
        if (after == null || after.isNegative()) throw new IllegalArgumentException("무료로 깨우기까지의 시간이 올바르지 않습니다.");
        freeHatchAfter = after;
    }

    public LocalDateTime freeHatchAt() {
        if (this.evolutionStage != EvolutionStage.EGG || isDead() || hatchFree() || this.eggSince == null) return null;
        return this.eggSince.plus(freeHatchAfter);
    }

    public boolean hatchFreeByWait(LocalDateTime now) {
        LocalDateTime at = freeHatchAt();
        return at != null && !now.isBefore(at);
    }

    public boolean hatchFree(LocalDateTime now) {
        return hatchFree() || hatchFreeByWait(now);
    }

    public boolean markLegacyEggIfMissing(LocalDateTime now) {
        if (this.evolutionStage != EvolutionStage.EGG || this.eggSince != null || now == null) return false;
        this.eggSince = now.minus(freeHatchAfter);
        return true;
    }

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

    public int championTier() { return BattleRules.championTier(battleWins(), battleLosses()); }

    public void recordBattle(int result) {
        addFatigue(FATIGUE_BATTLE);
        if (result > 0) this.battleWins = battleWins() + 1;
        else if (result < 0) this.battleLosses = battleLosses() + 1;
    }

    public String battleShortage(int cost) {
        if (this.hunger + cost > 100) return "배가 고파서";
        if (this.strength < cost) return "파워가 부족해서";
        return null;
    }

    public int level() { ensureLevel(); return this.level; }
    public int exp() { ensureLevel(); return this.exp; }
    public int expToNext() { return expRequired(level()); }

    private int expRequired(int lv) {
        int at = evolutionLevel();
        return at > 0 && lv >= at ? LevelRules.ZONE_EXP_PER_LEVEL : LevelRules.expToNext(lv);
    }
    public int pendingExp() { ensureLevel(); return this.pendingExp; }
    public int weightDg() { ensureLevel(); return this.weightDg; }
    public int might() { ensureLevel(); return this.might; }

    public int evolutionLevel() {
        return LevelRules.zoneStart(this.evolutionStage);
    }

    public int evolutionEndLevel() {
        return LevelRules.zoneEnd(this.evolutionStage);
    }

    public boolean isInEvolutionZone() {
        int at = evolutionLevel();
        return at > 0 && !isDead() && level() >= at;
    }

    public record TrainingGain(int exp, int winBonus) {
    }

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

    public static final int HUNT_COST = 1;
    public static final int HUNT_FATIGUE = 1;

    public int hunt() {
        return hunt(HUNT_COST);
    }

    public int hunt(int cost) {
        ensureLevel();
        int exp = DebuffRules.trainingExp(isInEvolutionZone() ? 1 : 2, this.poopCount);
        consumeForTraining(cost, cost);
        addFatigue(HUNT_FATIGUE);
        this.lastTrainedAt = LocalDateTime.now();
        addExp(exp);
        return exp;
    }

    public int claimExp() {
        ensureLevel();
        int before = this.level;
        addExp(this.pendingExp);
        this.pendingExp = 0;
        return this.level - before;
    }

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

    public boolean evolveIfOverdue() {
        int end = evolutionEndLevel();
        if (end == 0 || isDead() || level() <= end) return false;
        evolve(EvolutionRules.next(this.evolutionStage));
        return true;
    }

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

    public boolean isEvolutionReady() {
        return isInEvolutionZone();
    }

    public void evolveIfReady() {
        if (!isInEvolutionZone()) {
            throw new IllegalStateException("Lv." + evolutionLevel() + "부터 진화할 수 있어요.");
        }
        evolve(EvolutionRules.next(this.evolutionStage));
    }

    public void applyTime(LocalDateTime now, VitalsRule rule) {
        if (isDead() || this.evolutionStage == EvolutionStage.EGG) return;

        absorbDowntime(now, rule);

        if (this.sleeping) {
            LocalDateTime until = this.wakeAt != null && this.wakeAt.isBefore(now) ? this.wakeAt : now;
            tickFatigue(until);
            this.lastHungerTickAt = until;
            this.lastStrengthTickAt = until;
            this.lastPoopAt = until;
            if (until.isBefore(now)) { this.sleeping = false; this.wakeAt = null; }
        }
        tickFatigue(now);

        if (isBathing() || isAdventuring()) {
            this.lastHungerTickAt = now;
            this.lastStrengthTickAt = now;
            this.lastPoopAt = now;
        } else if (this.sleeping) {
            this.lastHungerTickAt = now;
            this.lastStrengthTickAt = now;
            this.lastPoopAt = now;
        } else {
            if (hasGoddessBlessing()) {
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
        this.digested = digested() + (this.hunger - before);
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

    public Duration lifeLeft(LocalDateTime now, VitalsRule rule) {
        LifeEnd end = lifeEnd(now, rule);
        return end == null ? null : end.left();
    }

    public enum LeaveCause { STARVE, EXHAUST, POOP }

    public record LifeEnd(Duration left, LeaveCause cause) {
    }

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

    @Transient
    @Getter(AccessLevel.NONE)
    private java.util.Set<LeaveCause> leftBecause;

    public java.util.Set<LeaveCause> leftBecause() {
        return this.leftBecause == null ? java.util.Set.of() : java.util.Collections.unmodifiableSet(this.leftBecause);
    }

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

    public static final int CHEAP_EVOLVE_PERCENT = 20;

    public void cheapEvolveUpTo(EvolutionStage reached) {
        this.cheapEvolveUpto = reached == EvolutionStage.CHILD || reached == EvolutionStage.ADULT ? reached.name() : null;
    }

    public int evolveInk(EvolutionStage next) {
        if (isStarter()) return 0;
        int price = EvolutionRules.evolveInk(next);
        if (price <= 0 || this.cheapEvolveUpto == null || next == null) return price;
        EvolutionStage upto;
        try { upto = EvolutionStage.valueOf(this.cheapEvolveUpto); } catch (IllegalArgumentException e) { return price; }
        return next.ordinal() <= upto.ordinal() ? Math.max(1, price * CHEAP_EVOLVE_PERCENT / 100) : price;
    }

    public static final int SOOTHE_DAYS = 3;

    public int soothes() {
        return this.sootheCount == null ? 0 : this.sootheCount;
    }

    public int soothe(java.time.LocalDate today) {
        if (!isDead()) throw new IllegalStateException("삐진 끄적이가 없어요.");
        if (!today.equals(this.soothedOn)) {
            this.sootheCount = soothes() + 1;
            this.soothedOn = today;
        }
        return soothes();
    }

    public boolean soothed() {
        return soothes() >= SOOTHE_DAYS;
    }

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

    public void reset(LocalDateTime now) {
        this.publicId = newPublicId();
        this.name = DEFAULT_NAME;
        this.status = PetStatus.ACTIVE;
        this.hatchCount = hatchCount();
        this.evolutionStage = EvolutionStage.EGG;
        this.eggSince = now;
        this.pendingImageKey = null;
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
        this.sootheCount = null;
        this.cheapEvolveUpto = null;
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
        this.sleepyStartHour = randomSleepyStartHour();
        this.babyImageBase64 = null;
        this.childImageBase64 = null;
        this.adultImageBase64 = null;
        this.babyImageKey = null;
        this.childImageKey = null;
        this.adultImageKey = null;
        this.sketchImageKey = null;
        this.digested = 0;
        this.sickSince = null;
        this.mendSince = null;
        this.starterId = null;
        this.pendingLookId = null;
        this.childLookId = null;
        this.adultLookId = null;
        this.ownDoodleId = null;
        this.retouchJson = null;
        this.babyFacing = null;
        this.childFacing = null;
        this.adultFacing = null;
        this.pendingFacing = null;
        this.pendingFacingStage = null;
    }
}
