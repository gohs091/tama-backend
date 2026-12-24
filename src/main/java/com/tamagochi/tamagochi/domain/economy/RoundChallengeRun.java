package com.tamagochi.tamagochi.domain.economy;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "round_challenge_run", indexes = @Index(name = "idx_round_challenge_run_day", columnList = "user_id, finish_date"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RoundChallengeRun {

    @Id
    @Column(name = "id", length = 36)
    private String id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    @Column(name = "finish_date")
    private LocalDate finishDate;

    @Column(name = "rounds")
    private Integer rounds;

    @Column(name = "earned")
    private Integer earned;

    @Column(name = "granted")
    private Integer granted;

    @Column(name = "progress_at")
    private LocalDateTime progressAt;

    @Column(name = "ad_bonus")
    private Integer adBonus;

    @Column(name = "ad_bonus_date")
    private LocalDate adBonusDate;

    public RoundChallengeRun(String id, Long userId, LocalDateTime startedAt) {
        this.id = id;
        this.userId = userId;
        this.startedAt = startedAt;
    }

    public boolean finished() {
        return finishedAt != null;
    }

    public int clearedRounds() {
        return rounds == null ? 0 : rounds;
    }

    public boolean adBonusPaid() {
        return adBonus != null;
    }

    public void payAdBonus(int bonus, LocalDate day) {
        this.adBonus = bonus;
        this.adBonusDate = day;
    }

    public Duration sinceFinished(LocalDateTime now) {
        return Duration.between(finishedAt, now);
    }

    public Duration sinceActive(LocalDateTime now) {
        return Duration.between(progressAt == null ? startedAt : progressAt, now);
    }

    public void progress(int rounds, LocalDateTime now) {
        this.rounds = rounds;
        this.progressAt = now;
    }

    public void finish(int rounds, int earned, int granted, LocalDateTime now) {
        this.rounds = rounds;
        this.earned = earned;
        this.granted = granted;
        this.finishedAt = now;
        this.finishDate = now.toLocalDate();
    }
}
