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

    public RoundChallengeRun(String id, Long userId, LocalDateTime startedAt) {
        this.id = id;
        this.userId = userId;
        this.startedAt = startedAt;
    }

    public boolean finished() {
        return finishedAt != null;
    }

    public Duration elapsed(LocalDateTime now) {
        return Duration.between(startedAt, now);
    }

    public void finish(int rounds, int earned, int granted, LocalDateTime now) {
        this.rounds = rounds;
        this.earned = earned;
        this.granted = granted;
        this.finishedAt = now;
        this.finishDate = now.toLocalDate();
    }
}
