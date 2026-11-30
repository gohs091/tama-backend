package com.tamagochi.tamagochi.domain.duel;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 기기에서 판정한 듀얼 한 판의 결과 (수집 기록일 뿐이다. 보상 · 순위 · 전적 어디에도 쓰지 않는다).
 * 누구의 어느 끄적이가 어떤 가방과 작전으로, 어떤 상대와 붙어 이겼는지, 몇 턴이었는지, 어느 판정 규칙이었는지.
 * 앱이 보낸 값을 다듬어 그대로 적는다 (DuelResultRecorder). 끄적이의 단계는 서버가 적을 때의 값이다.
 */
@Entity
@Table(name = "duel_result",
        indexes = {@Index(name = "idx_duel_result_user", columnList = "user_id, created_at"),
                   @Index(name = "idx_duel_result_created", columnList = "created_at")})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DuelResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** 지금 끄적이 (없으면 null) */
    @Column(name = "pet_public_id", length = 32)
    private String petPublicId;
    /** 적을 때 끄적이의 단계: EGG | BABY | CHILD | ADULT (없으면 null) */
    @Column(name = "pet_stage", length = 10)
    private String petStage;

    /** DUEL(한 판) | LEAGUE(대회 안의 한 판) */
    @Column(name = "duel_mode", nullable = false, length = 10)
    private String duelMode;
    /** 대회 라운드 (1부터, 대회가 아니면 null) */
    @Column(name = "league_round")
    private Integer leagueRound;

    /** 들고 간 주머니 다섯 (빈 칸은 빈 글자, 쉼표로 잇는다) */
    @Column(name = "pockets", length = 210)
    private String pockets;
    @Column(name = "plan_id", length = 20)
    private String planId;

    /** 상대 종류 (예: SPAR · GHOST, 앱이 정한다) · 상대 이름 · 상대의 키운 단계 0~2 */
    @Column(name = "foe_kind", length = 20)
    private String foeKind;
    @Column(name = "foe_key", length = 60)
    private String foeKey;
    @Column(name = "foe_grown")
    private Integer foeGrown;

    /** 이겼다 true · 졌다 false · 비김 null */
    @Column(name = "won")
    private Boolean won;
    @Column(name = "turns")
    private Integer turns;
    @Column(name = "life_me")
    private Integer lifeMe;
    @Column(name = "life_foe")
    private Integer lifeFoe;

    /** 판정 규칙 판 (앱이 보낸 글자) */
    @Column(name = "rule_version", length = 20)
    private String ruleVersion;

    /** 받은 때 (한국 시간) */
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public DuelResult(Long userId, String petPublicId, String petStage, String duelMode, Integer leagueRound,
                      String pockets, String planId, String foeKind, String foeKey, Integer foeGrown,
                      Boolean won, Integer turns, Integer lifeMe, Integer lifeFoe, String ruleVersion, LocalDateTime createdAt) {
        this.userId = userId;
        this.petPublicId = petPublicId;
        this.petStage = petStage;
        this.duelMode = duelMode;
        this.leagueRound = leagueRound;
        this.pockets = pockets;
        this.planId = planId;
        this.foeKind = foeKind;
        this.foeKey = foeKey;
        this.foeGrown = foeGrown;
        this.won = won;
        this.turns = turns;
        this.lifeMe = lifeMe;
        this.lifeFoe = lifeFoe;
        this.ruleVersion = ruleVersion;
        this.createdAt = createdAt;
    }
}
