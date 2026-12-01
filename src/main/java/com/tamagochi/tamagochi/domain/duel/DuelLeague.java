package com.tamagochi.tamagochi.domain.duel;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 매일 대회 한 번 (duel-pvp-api-note.md 4장). 대회 날(league_day)마다 1회차부터: 정원이 차서 일찍 출발하면 그날 다음 회차를 새로 받는다.
 * OPEN(신청 받는 중) → RUNNING(출발: 신청마다 저장본을 떴다, 계산 중) → DONE(결과가 다 적혔다) · CANCELLED(출발 때 2명이 안 됨: TOO_FEW) · FAILED(계산 오류)
 * 출발 · 계산은 각각 한 트랜잭션이라 서버가 다시 시작해도 RUNNING 이면 저장본으로 다시 계산한다 (두 번 돌리거나 빠뜨리지 않는다).
 */
@Entity
@Table(name = "duel_league",
        uniqueConstraints = @UniqueConstraint(name = "uk_duel_league_day_round", columnNames = {"league_day", "round_no"}),
        indexes = @Index(name = "idx_duel_league_status", columnList = "status"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DuelLeague {

    public static final String OPEN = "OPEN", RUNNING = "RUNNING", DONE = "DONE", CANCELLED = "CANCELLED", FAILED = "FAILED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 대회 날 (그날 밤 9시가 마감) */
    @Column(name = "league_day", nullable = false)
    private LocalDate leagueDay;
    /** 그날 몇 번째 대회 (1부터) */
    @Column(name = "round_no", nullable = false)
    private Integer roundNo;

    @Column(name = "status", nullable = false, length = 10)
    private String status;
    /** CANCELLED 의 까닭 (TOO_FEW) · FAILED 의 까닭 (ERROR) */
    @Column(name = "reason", length = 20)
    private String reason;

    /** 대회 씨앗 (제비 · 판마다의 판 번호를 여기서 낸다) */
    @Column(name = "seed", nullable = false)
    private Long seed;
    /** 정원 */
    @Column(name = "cap", nullable = false)
    private Integer cap;

    /** 출발 때 나간 인원 (저장본을 뜬 사람. 출발 전 null) */
    @Column(name = "entrants")
    private Integer entrants;
    /** FINAL_ONLY · ROUND_ROBIN · SWISS (출발 전 null) */
    @Column(name = "format", length = 20)
    private String format;
    @Column(name = "swiss_rounds")
    private Integer swissRounds;
    @Column(name = "cut")
    private Integer cut;

    @Column(name = "opened_at", nullable = false)
    private LocalDateTime openedAt;
    /** 마감 (대회 날 밤 9시). 이 때가 되거나 정원이 차면 출발 */
    @Column(name = "starts_at", nullable = false)
    private LocalDateTime startsAt;
    @Column(name = "started_at")
    private LocalDateTime startedAt;
    /** FULL(정원) · CLOCK(밤 9시) */
    @Column(name = "started_by", length = 10)
    private String startedBy;
    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    public DuelLeague(LocalDate leagueDay, int roundNo, long seed, int cap, LocalDateTime startsAt, LocalDateTime now) {
        this.leagueDay = leagueDay;
        this.roundNo = roundNo;
        this.status = OPEN;
        this.seed = seed;
        this.cap = cap;
        this.startsAt = startsAt;
        this.openedAt = now;
    }

    public boolean open() {
        return OPEN.equals(status);
    }

    /** 출발: 저장본을 뜬 인원이 2명 아래면 열리지 않는다 */
    public void depart(int entrants, String format, int swissRounds, int cut, String startedBy, LocalDateTime now) {
        this.entrants = entrants;
        this.startedAt = now;
        this.startedBy = startedBy;
        if (format == null) {
            this.status = CANCELLED;
            this.reason = "TOO_FEW";
            this.finishedAt = now;
            return;
        }
        this.status = RUNNING;
        this.format = format;
        this.swissRounds = swissRounds;
        this.cut = cut;
    }

    public void finish(LocalDateTime now) {
        this.status = DONE;
        this.finishedAt = now;
    }

    public void fail(LocalDateTime now) {
        this.status = FAILED;
        this.reason = "ERROR";
        this.finishedAt = now;
    }
}
