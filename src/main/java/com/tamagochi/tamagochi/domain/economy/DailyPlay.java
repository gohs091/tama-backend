package com.tamagochi.tamagochi.domain.economy;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 유저 · 한국 날짜마다 한 줄: 그날 광장에서 잡은 수, 스파링 판 수, 먹인 고기 + 알약 수.
 * 사냥 · 스파링의 하루 상한과 잉크 퀘스트의 세기가 이 줄을 읽는다 (DailyPlayService).
 * pet_grow_day 와 달리 끄적이가 아니라 유저마다고, 지급과 같은 트랜잭션에서 쿼리로만 올린다 (엔티티를 고쳐 저장하지 않는다).
 */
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

    /** 한국 날짜 */
    @Column(name = "play_date", nullable = false)
    private LocalDate playDate;

    /** 그날 광장에서 잡은 수 (지급된 것만) */
    @Column(name = "hunts", nullable = false)
    private int hunts;

    /** 그날 스파링 판 수 (결과가 제출된 것만) */
    @Column(name = "spars", nullable = false)
    private int spars;

    /** 그날 먹인 고기 + 알약 수 (한 판만큼 회복은 먹인 개수만큼) */
    @Column(name = "cares", nullable = false)
    private int cares;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
