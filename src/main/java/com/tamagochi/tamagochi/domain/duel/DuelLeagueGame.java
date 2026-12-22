package com.tamagochi.tamagochi.domain.duel;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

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
    @Column(name = "match_id")
    private Long matchId;
    @Column(name = "winner_entry_id", nullable = false)
    private Long winnerEntryId;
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
