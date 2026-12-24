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

    @Column(name = "paid_date")
    private LocalDate paidDate;

    @Column(name = "paid_on_date")
    private Integer paidOnDate;

    @Column(name = "finish_earned")
    private Integer finishEarned;

    @Column(name = "finish_granted")
    private Integer finishGranted;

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

    public int earnedInk() {
        return earned == null ? 0 : earned;
    }

    public int grantedInk() {
        return granted == null ? 0 : granted;
    }

    public int finishEarnedInk() {
        return finishEarned == null ? earnedInk() : finishEarned;
    }

    public int finishGrantedInk() {
        return finishGranted == null ? grantedInk() : finishGranted;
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

    public void progress(int rounds, int earned, int granted, LocalDateTime now) {
        pay(rounds, earned, granted, now.toLocalDate());
        this.progressAt = now;
    }

    public void finish(int rounds, int earned, int granted, LocalDateTime now) {
        pay(rounds, earned, granted, now.toLocalDate());
        this.finishEarned = earned;
        this.finishGranted = granted;
        this.finishedAt = now;
        this.finishDate = now.toLocalDate();
    }

    private void pay(int rounds, int earned, int granted, LocalDate day) {
        this.rounds = rounds;
        this.earned = earnedInk() + earned;
        this.granted = grantedInk() + granted;
        this.paidOnDate = day.equals(paidDate) ? paidOnDate + granted : granted;
        this.paidDate = day;
    }
}
