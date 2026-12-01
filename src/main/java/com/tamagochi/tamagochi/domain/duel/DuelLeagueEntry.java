package com.tamagochi.tamagochi.domain.duel;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 매일 대회 신청 하나. 신청을 취소하면 줄을 지운다 (출발 전까지만).
 * 출발할 때 그 순간의 끄적이 + 가방을 저장본(snapshot, DuelInput JSON)으로 떠서 대회 내내 쓴다. 그때 나갈 수 없으면 dropped 에 까닭(NO_PET · EGG · BAG_NOT_READY).
 * 대회가 끝나면 이 대회 안의 번호(entry_no) · 예선 성적 · 결선 시드 · 마지막 순위가 적힌다.
 */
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

    /** 출발 때 뜬 저장본 (DuelInput JSON: 끄적이 · 가방 · 작전). 가방이 들어 있으니 밖으로 보내지 않는다 */
    @Column(name = "snapshot", columnDefinition = "TEXT")
    private String snapshot;
    @Column(name = "pet_public_id", length = 32)
    private String petPublicId;
    /** 출발 때 나갈 수 없어 빠진 까닭 */
    @Column(name = "dropped", length = 20)
    private String dropped;

    /** 이 대회 안의 번호 (1부터, 신청 순서. 빠진 사람은 null) */
    @Column(name = "entry_no")
    private Integer entryNo;
    @Column(name = "wins")
    private Integer wins;
    @Column(name = "losses")
    private Integer losses;
    @Column(name = "byes")
    private Integer byes;
    /** 예선 하트 차이 합 (화면 하트) */
    @Column(name = "diff")
    private Integer diff;
    @Column(name = "swiss_rank")
    private Integer swissRank;
    /** 결선 시드 (1부터, 못 올랐으면 0) */
    @Column(name = "final_seed")
    private Integer finalSeed;
    /** 마지막 순위 (1부터) */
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
