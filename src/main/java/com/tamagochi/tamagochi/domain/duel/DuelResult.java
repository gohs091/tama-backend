package com.tamagochi.tamagochi.domain.duel;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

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

    @Column(name = "pet_public_id", length = 32)
    private String petPublicId;
    @Column(name = "pet_stage", length = 10)
    private String petStage;

    @Column(name = "duel_mode", nullable = false, length = 10)
    private String duelMode;
    @Column(name = "league_round")
    private Integer leagueRound;

    @Column(name = "pockets", length = 210)
    private String pockets;
    @Column(name = "plan_id", length = 20)
    private String planId;

    @Column(name = "foe_kind", length = 20)
    private String foeKind;
    @Column(name = "foe_key", length = 60)
    private String foeKey;
    @Column(name = "foe_grown")
    private Integer foeGrown;

    @Column(name = "won")
    private Boolean won;
    @Column(name = "turns")
    private Integer turns;
    @Column(name = "life_me")
    private Integer lifeMe;
    @Column(name = "life_foe")
    private Integer lifeFoe;

    @Column(name = "rule_version", length = 20)
    private String ruleVersion;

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
