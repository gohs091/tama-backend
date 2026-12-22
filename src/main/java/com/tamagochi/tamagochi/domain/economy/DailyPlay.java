package com.tamagochi.tamagochi.domain.economy;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "daily_play",
        uniqueConstraints = @UniqueConstraint(name = "uk_daily_play", columnNames = {"user_id", "play_date"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DailyPlay {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "play_date", nullable = false)
    private LocalDate playDate;

    @Column(name = "hunts", nullable = false)
    private int hunts;

    @Column(name = "spars", nullable = false)
    private int spars;

    @Column(name = "cares", nullable = false)
    private int cares;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
