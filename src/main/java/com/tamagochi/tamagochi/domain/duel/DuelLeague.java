package com.tamagochi.tamagochi.domain.duel;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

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

    @Column(name = "league_day", nullable = false)
    private LocalDate leagueDay;
    @Column(name = "round_no", nullable = false)
    private Integer roundNo;

    @Column(name = "status", nullable = false, length = 10)
    private String status;
    @Column(name = "reason", length = 20)
    private String reason;

    @Column(name = "seed", nullable = false)
    private Long seed;
    @Column(name = "cap", nullable = false)
    private Integer cap;

    @Column(name = "entrants")
    private Integer entrants;
    @Column(name = "format", length = 20)
    private String format;
    @Column(name = "swiss_rounds")
    private Integer swissRounds;
    @Column(name = "cut")
    private Integer cut;

    @Column(name = "opened_at", nullable = false)
    private LocalDateTime openedAt;
    @Column(name = "starts_at", nullable = false)
    private LocalDateTime startsAt;
    @Column(name = "started_at")
    private LocalDateTime startedAt;
    @Column(name = "started_by", length = 10)
    private String startedBy;
    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    @Column(name = "prize_entry_id")
    private Long prizeEntryId;
    @Column(name = "prize_ink")
    private Integer prizeInk;
    @Column(name = "prize_red_ink")
    private Integer prizeRedInk;
    @Column(name = "prize_state", length = 10)
    private String prizeState;
    @Column(name = "prize_note", length = 20)
    private String prizeNote;
    @Column(name = "prize_at")
    private LocalDateTime prizeAt;

    public static final String PRIZE_PENDING = "PENDING", PRIZE_PAID = "PAID", PRIZE_SKIPPED = "SKIPPED";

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

    public void prize(Long winnerEntryId, int ink, int redInk) {
        if (ink <= 0 && redInk <= 0) return;
        this.prizeEntryId = winnerEntryId;
        this.prizeInk = Math.max(0, ink);
        this.prizeRedInk = Math.max(0, redInk);
        this.prizeState = PRIZE_PENDING;
    }

    public boolean prizePending() {
        return PRIZE_PENDING.equals(prizeState);
    }

    public void prizePaid(LocalDateTime now) {
        this.prizeState = PRIZE_PAID;
        this.prizeAt = now;
    }

    public void prizeSkipped(String why, LocalDateTime now) {
        this.prizeState = PRIZE_SKIPPED;
        this.prizeNote = why;
        this.prizeAt = now;
    }

    public void fail(LocalDateTime now) {
        this.status = FAILED;
        this.reason = "ERROR";
        this.finishedAt = now;
    }
}
