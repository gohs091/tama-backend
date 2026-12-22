package com.tamagochi.tamagochi.domain.duel;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "duel_league_entry",
        uniqueConstraints = @UniqueConstraint(name = "uk_duel_league_entry", columnNames = {"league_id", "user_id"}),
        indexes = @Index(name = "idx_duel_league_entry_user", columnList = "user_id, id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DuelLeagueEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "league_id", nullable = false)
    private Long leagueId;
    @Column(name = "user_id", nullable = false)
    private Long userId;
    @Column(name = "signed_at", nullable = false)
    private LocalDateTime signedAt;

    @Column(name = "snapshot", columnDefinition = "TEXT")
    private String snapshot;
    @Column(name = "pet_public_id", length = 32)
    private String petPublicId;
    @Column(name = "dropped", length = 20)
    private String dropped;

    @Column(name = "entry_no")
    private Integer entryNo;
    @Column(name = "wins")
    private Integer wins;
    @Column(name = "losses")
    private Integer losses;
    @Column(name = "byes")
    private Integer byes;
    @Column(name = "diff")
    private Integer diff;
    @Column(name = "swiss_rank")
    private Integer swissRank;
    @Column(name = "final_seed")
    private Integer finalSeed;
    @Column(name = "final_rank")
    private Integer finalRank;

    public DuelLeagueEntry(Long leagueId, Long userId, LocalDateTime signedAt) {
        this.leagueId = leagueId;
        this.userId = userId;
        this.signedAt = signedAt;
    }

    public void snapshot(String petPublicId, String json, int entryNo) {
        this.petPublicId = petPublicId;
        this.snapshot = json;
        this.entryNo = entryNo;
    }

    public void drop(String why) {
        this.dropped = why;
    }

    public void result(int wins, int losses, int byes, int diff, int swissRank, int finalSeed, int finalRank) {
        this.wins = wins;
        this.losses = losses;
        this.byes = byes;
        this.diff = diff;
        this.swissRank = swissRank;
        this.finalSeed = finalSeed;
        this.finalRank = finalRank;
    }
}
