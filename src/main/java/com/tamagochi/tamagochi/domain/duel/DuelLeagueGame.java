package com.tamagochi.tamagochi.domain.duel;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 매일 대회의 대진 한 줄: 단계(SWISS 예선 · LEAGUE 리그 · FINAL 결선) · 판(round) · 자리(table) · 두 사람(신청 줄) · 판 번호 · 결과.
 * b_entry_id 가 null 이면 부전승(판 없음). 판의 계산 입력과 턴은 duel_match 에 있다.
 */
@Entity
@Table(name = "duel_league_game",
        uniqueConstraints = @UniqueConstraint(name = "uk_duel_league_game", columnNames = {"league_id", "stage", "round_no", "table_no"}),
        indexes = @Index(name = "idx_duel_league_game_league", columnList = "league_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DuelLeagueGame {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "league_id", nullable = false)
    private Long leagueId;
    @Column(name = "stage", nullable = false, length = 10)
    private String stage;
    @Column(name = "round_no", nullable = false)
    private Integer roundNo;
    @Column(name = "table_no", nullable = false)
    private Integer tableNo;

    @Column(name = "a_entry_id", nullable = false)
    private Long aEntryId;
    @Column(name = "b_entry_id")
    private Long bEntryId;
    /** duel_match.id (부전승이면 null) */
    @Column(name = "match_id")
    private Long matchId;
    @Column(name = "winner_entry_id", nullable = false)
    private Long winnerEntryId;
    /** 화면 하트 (0 아래는 0). 부전승이면 null */
    @Column(name = "life_a")
    private Integer lifeA;
    @Column(name = "life_b")
    private Integer lifeB;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public DuelLeagueGame(Long leagueId, String stage, int roundNo, int tableNo, Long aEntryId, Long bEntryId, Long matchId,
                          Long winnerEntryId, Integer lifeA, Integer lifeB, LocalDateTime createdAt) {
        this.leagueId = leagueId;
        this.stage = stage;
        this.roundNo = roundNo;
        this.tableNo = tableNo;
        this.aEntryId = aEntryId;
        this.bEntryId = bEntryId;
        this.matchId = matchId;
        this.winnerEntryId = winnerEntryId;
        this.lifeA = lifeA;
        this.lifeB = lifeB;
        this.createdAt = createdAt;
    }
}
