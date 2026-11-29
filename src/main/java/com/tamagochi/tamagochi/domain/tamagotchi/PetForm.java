package com.tamagochi.tamagochi.domain.tamagotchi;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 끄적이의 모습 하나가 생긴 순간 (부화로 낙서, 진화로 스케치 · 완성작). 카드 듀얼에서 모습마다 숫자를 정하려고 원재료만 남긴다 (PetFormRecorder).
 * tamagotchi 는 진화하면 잉크 칸을 비우고, 다시 시작하면 같은 행을 덮어쓰므로 여기에 따로 적어 둔다.
 * 끄적이는 밖으로 보이는 ID(pet_public_id)로 가리키고, 한 끄적이의 한 모습은 한 줄이다.
 * 기술 숫자 · 타입 · 고유 효과는 여기 두지 않는다: 규칙이 정해지면 이 원재료와 규칙 버전으로 계산한다.
 * 고유 효과처럼 확률로 정할 것은 진화 순간에 굴린 난수(effect_roll · effect_pick)만 적어 두어, 표가 바뀌어도 같은 끄적이는 같은 결과가 나온다.
 * 종류 · 단계 · 등급은 글자로 둔다 (값이 늘어도 열을 고치지 않게).
 */
@Entity
@Table(name = "pet_form",
        uniqueConstraints = @UniqueConstraint(name = "uk_pet_form_pet_stage", columnNames = {"pet_public_id", "stage"}),
        indexes = @Index(name = "idx_pet_form_user", columnList = "user_id, created_at"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PetForm {

    /** 이 줄을 어떻게 알게 됐나: 진화하는 순간 적었다 (나중에 되살린 줄과 가르려고 둔다) */
    public static final String SOURCE_RECORDED = "RECORDED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "pet_public_id", nullable = false, length = 32)
    private String petPublicId;

    /** 이 모습: BABY | CHILD | ADULT (EvolutionStage) */
    @Column(name = "stage", nullable = false, length = 10)
    private String stage;

    /** 진화 전 단계: EGG | BABY | CHILD */
    @Column(name = "from_stage", nullable = false, length = 10)
    private String fromStage;

    /** HATCH(부화) | MANUAL(진화 가능 구간에서 직접) | AUTO(구간 끝을 넘겨 저절로) | FORCED(그 밖, 개발용 강제 진화) */
    @Column(name = "how", nullable = false, length = 10)
    private String how;

    /** 진화하는 순간 잉크 칸 세 개 그대로 (진화가 비우는 칸). 없으면 null */
    @Column(name = "ink_main", length = 40)
    private String inkMain;
    @Column(name = "ink_family1", length = 40)
    private String inkFamily1;
    @Column(name = "ink_family2", length = 40)
    private String inkFamily2;

    /** 쓰인 잉크 하나: 대표 칸, 없으면 첫 계열 칸 (금테 · 진화 그림과 같은 규칙). 없으면 null */
    @Column(name = "ink_used", length = 40)
    private String inkUsed;

    /** 쓰인 잉크의 그때 등급: FAMILY(계열 잉크) | COMMON | RARE | LEGEND. 잉크가 없거나 모르는 id 면 null */
    @Column(name = "ink_grade", length = 10)
    private String inkGrade;

    /** 쓰인 잉크의 집 구역 (지역 잉크만. 계열 잉크 · 모르는 id 면 null) */
    @Column(name = "ink_region", length = 40)
    private String inkRegion;

    /** RECORDED (진화하는 순간 적음) */
    @Column(name = "ink_source", nullable = false, length = 10)
    private String inkSource;

    // ── 진화 직전 값

    @Column(name = "level", nullable = false)
    private int level;
    @Column(name = "exp", nullable = false)
    private int exp;
    /** 지금 단계를 시작한 레벨 */
    @Column(name = "stage_start_level", nullable = false)
    private int stageStartLevel;
    /** 지금 단계의 진화 가능 구간 (알·완성작은 0) */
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
    /** 파워 (알약) */
    @Column(name = "strength", nullable = false)
    private int strength;
    /** 포만감 (100 - hunger) */
    @Column(name = "satiety", nullable = false)
    private int satiety;
    @Column(name = "poop_count", nullable = false)
    private int poopCount;
    @Column(name = "feed_count", nullable = false)
    private int feedCount;
    @Column(name = "faction", length = 50)
    private String faction;

    /** 진화 전에 금테가 켜져 있었다 (전설 잉크로 진화한 적이 있다) */
    @Column(name = "legend_glow_before", nullable = false)
    private boolean legendGlowBefore;
    /** 이번 단계 배틀 등급 (0 없음, 1 챔피언, 2 그랜드 챔피언). 진화하며 위력 보너스를 받는다 */
    @Column(name = "champion_tier", nullable = false)
    private int championTier;
    @Column(name = "spar_wins", nullable = false)
    private int sparWins;
    @Column(name = "spar_losses", nullable = false)
    private int sparLosses;

    /** 진화 순간에 굴린 0~1 난수: 고유 효과가 붙는가 */
    @Column(name = "effect_roll", nullable = false)
    private double effectRoll;
    /** 진화 순간에 굴린 0~1 난수: 후보 중 무엇인가 */
    @Column(name = "effect_pick", nullable = false)
    private double effectPick;

    /** 진화한 때 (한국 시간) */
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
