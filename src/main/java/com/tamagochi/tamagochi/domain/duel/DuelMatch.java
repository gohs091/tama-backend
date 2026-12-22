package com.tamagochi.tamagochi.domain.duel;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "duel_match",
        indexes = {@Index(name = "idx_duel_match_a", columnList = "a_user_id, created_at"),
                   @Index(name = "idx_duel_match_b", columnList = "b_user_id, created_at"),
                   @Index(name = "idx_duel_match_league", columnList = "league_id")})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DuelMatch {

    public static final String FRIENDLY = "FRIENDLY";
    public static final String LEAGUE = "LEAGUE";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "kind", nullable = false, length = 10)
    private String kind;

    @Column(name = "a_user_id", nullable = false)
    private Long aUserId;
    @Column(name = "b_user_id", nullable = false)
    private Long bUserId;
    @Column(name = "a_pet_public_id", length = 32)
    private String aPetPublicId;
    @Column(name = "b_pet_public_id", length = 32)
    private String bPetPublicId;

    @Column(name = "seed", nullable = false)
    private Integer seed;
    @Column(name = "rule_version", nullable = false, length = 20)
    private String ruleVersion;

    @Column(name = "a_input", nullable = false, columnDefinition = "TEXT")
    private String aInput;
    @Column(name = "b_input", nullable = false, columnDefinition = "TEXT")
    private String bInput;

    @Column(name = "winner", nullable = false)
    private Integer winner;
    @Column(name = "turns", nullable = false)
    private Integer turns;
    @Column(name = "life_a", nullable = false)
    private Integer lifeA;
    @Column(name = "life_b", nullable = false)
    private Integer lifeB;

    @Column(name = "league_id")
    private Long leagueId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public DuelMatch(String kind, Long aUserId, Long bUserId, String aPetPublicId, String bPetPublicId, int seed, String ruleVersion,
                     String aInput, String bInput, int winner, int turns, int lifeA, int lifeB, Long leagueId, LocalDateTime createdAt) {
        this.kind = kind;
        this.aUserId = aUserId;
        this.bUserId = bUserId;
        this.aPetPublicId = aPetPublicId;
        this.bPetPublicId = bPetPublicId;
        this.seed = seed;
        this.ruleVersion = ruleVersion;
        this.aInput = aInput;
        this.bInput = bInput;
        this.winner = winner;
        this.turns = turns;
        this.lifeA = lifeA;
        this.lifeB = lifeB;
        this.leagueId = leagueId;
        this.createdAt = createdAt;
    }

    public int sideOf(Long userId) {
        if (userId == null) return -1;
        if (userId.equals(aUserId)) return 0;
        if (userId.equals(bUserId)) return 1;
        return -1;
    }
}
