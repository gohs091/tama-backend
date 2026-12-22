package com.tamagochi.tamagochi.domain.tamagotchi;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "pet_form",
        uniqueConstraints = @UniqueConstraint(name = "uk_pet_form_pet_stage", columnNames = {"pet_public_id", "stage"}),
        indexes = @Index(name = "idx_pet_form_user", columnList = "user_id, created_at"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PetForm {
    public static final String SOURCE_RECORDED = "RECORDED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "pet_public_id", nullable = false, length = 32)
    private String petPublicId;

    @Column(name = "stage", nullable = false, length = 10)
    private String stage;

    @Column(name = "from_stage", nullable = false, length = 10)
    private String fromStage;

    @Column(name = "how", nullable = false, length = 10)
    private String how;

    @Column(name = "ink_main", length = 40)
    private String inkMain;
    @Column(name = "ink_family1", length = 40)
    private String inkFamily1;
    @Column(name = "ink_family2", length = 40)
    private String inkFamily2;

    @Column(name = "ink_used", length = 40)
    private String inkUsed;

    @Column(name = "ink_grade", length = 10)
    private String inkGrade;

    @Column(name = "ink_region", length = 40)
    private String inkRegion;

    @Column(name = "ink_source", nullable = false, length = 10)
    private String inkSource;

    @Column(name = "level", nullable = false)
    private int level;
    @Column(name = "exp", nullable = false)
    private int exp;
    @Column(name = "stage_start_level", nullable = false)
    private int stageStartLevel;
    @Column(name = "zone_start", nullable = false)
    private int zoneStart;
    @Column(name = "zone_end", nullable = false)
    private int zoneEnd;
    @Column(name = "in_zone", nullable = false)
    private boolean inZone;

    @Column(name = "might", nullable = false)
    private int might;
    @Column(name = "weight_dg", nullable = false)
    private int weightDg;
    @Column(name = "strength", nullable = false)
    private int strength;
    @Column(name = "satiety", nullable = false)
    private int satiety;
    @Column(name = "poop_count", nullable = false)
    private int poopCount;
    @Column(name = "feed_count", nullable = false)
    private int feedCount;
    @Column(name = "faction", length = 50)
    private String faction;

    @Column(name = "legend_glow_before", nullable = false)
    private boolean legendGlowBefore;
    @Column(name = "champion_tier", nullable = false)
    private int championTier;
    @Column(name = "spar_wins", nullable = false)
    private int sparWins;
    @Column(name = "spar_losses", nullable = false)
    private int sparLosses;

    @Column(name = "effect_roll", nullable = false)
    private double effectRoll;
    @Column(name = "effect_pick", nullable = false)
    private double effectPick;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public PetForm(Long userId, EvolutionTrace t, String inkGrade, String inkRegion, double effectRoll, double effectPick, LocalDateTime createdAt) {
        this.userId = userId;
        this.petPublicId = t.petPublicId();
        this.stage = t.to().name();
        this.fromStage = t.from().name();
        this.how = t.how().name();
        this.inkMain = t.inkMain();
        this.inkFamily1 = t.inkFamily1();
        this.inkFamily2 = t.inkFamily2();
        this.inkUsed = t.inkUsed();
        this.inkGrade = inkGrade;
        this.inkRegion = inkRegion;
        this.inkSource = SOURCE_RECORDED;
        this.level = t.level();
        this.exp = t.exp();
        this.stageStartLevel = t.stageStartLevel();
        this.zoneStart = t.zoneStart();
        this.zoneEnd = t.zoneEnd();
        this.inZone = t.inZone();
        this.might = t.might();
        this.weightDg = t.weightDg();
        this.strength = t.strength();
        this.satiety = t.satiety();
        this.poopCount = t.poopCount();
        this.feedCount = t.feedCount();
        this.faction = t.faction();
        this.legendGlowBefore = t.legendGlow();
        this.championTier = t.championTier();
        this.sparWins = t.sparWins();
        this.sparLosses = t.sparLosses();
        this.effectRoll = effectRoll;
        this.effectPick = effectPick;
        this.createdAt = createdAt;
    }
}
