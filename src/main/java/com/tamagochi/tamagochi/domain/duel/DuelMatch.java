package com.tamagochi.tamagochi.domain.duel;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 서버가 판정한 사람끼리의 카드 듀얼 한 판 (광장 1대1 친선 · 매일 대회). 판 번호는 id.
 * 턴 목록은 적지 않는다: 두 쪽의 계산 입력(a_input · b_input, JSON)과 판 번호(seed) · 규칙 판(rule_version)으로 다시 계산하면 같은 판이 나온다.
 * 결과(이긴 쪽 · 턴 수 · 남은 하트)는 규칙이 바뀌어도 보이게 따로 적는다. 보상은 없다.
 */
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

    /** FRIENDLY(광장 1대1) | LEAGUE(매일 대회 안의 한 판) */
    @Column(name = "kind", nullable = false, length = 10)
    private String kind;

    /** 앞자리(판정의 0번 쪽: 신청한 사람 · 대회의 위 시드) */
    @Column(name = "a_user_id", nullable = false)
    private Long aUserId;
    @Column(name = "b_user_id", nullable = false)
    private Long bUserId;
    @Column(name = "a_pet_public_id", length = 32)
    private String aPetPublicId;
    @Column(name = "b_pet_public_id", length = 32)
    private String bPetPublicId;

    /** 판 번호 (판정의 난수 씨앗, 1 ~ 10억) */
    @Column(name = "seed", nullable = false)
    private Integer seed;
    /** 판정 규칙 판 (DuelRules.RULE_VERSION) */
    @Column(name = "rule_version", nullable = false, length = 20)
    private String ruleVersion;

    /** 두 쪽의 계산 입력 (DuelInput JSON: 끄적이 · 가방 · 작전 · 그림 키). 가방이 들어 있으니 밖으로 그대로 보내지 않는다 */
    @Column(name = "a_input", nullable = false, columnDefinition = "TEXT")
    private String aInput;
    @Column(name = "b_input", nullable = false, columnDefinition = "TEXT")
    private String bInput;

    /** 0 = a · 1 = b (같은 하트도 판정이 한쪽을 정한다) */
    @Column(name = "winner", nullable = false)
    private Integer winner;
    @Column(name = "turns", nullable = false)
    private Integer turns;
    /** 남은 하트 (판정 값 그대로라 0 아래일 수 있다) */
    @Column(name = "life_a", nullable = false)
    private Integer lifeA;
    @Column(name = "life_b", nullable = false)
    private Integer lifeB;

    /** 대회 판이면 그 대회 (duel_league.id), 아니면 null */
    @Column(name = "league_id")
    private Long leagueId;

    /** 만든 때 (한국 시간) */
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

    /** 이 사람이 몇 번 쪽인지 (안 꼈으면 -1) */
    public int sideOf(Long userId) {
        if (userId == null) return -1;
        if (userId.equals(aUserId)) return 0;
        if (userId.equals(bUserId)) return 1;
        return -1;
    }
}
