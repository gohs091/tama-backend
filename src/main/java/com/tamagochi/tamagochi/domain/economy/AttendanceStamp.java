package com.tamagochi.tamagochi.domain.economy;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 출석 도장 하나에 한 줄 (유저 · 한국 날짜마다 하나). 지금 상태(몇 번째 칸, 며칠째 이어서)는 마지막 줄에서 읽는다 (AttendanceService).
 * 줄은 INSERT IGNORE 쿼리로만 만든다 — 바뀐 줄 수가 1이면 내가 찍은 것이다.
 */
@Entity
@Table(name = "attendance_stamp",
        uniqueConstraints = @UniqueConstraint(name = "uk_attendance_stamp", columnNames = {"user_id", "stamp_date"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AttendanceStamp {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** 한국 날짜 */
    @Column(name = "stamp_date", nullable = false)
    private LocalDate stampDate;

    /** 이번 도장이 찍힌 칸 (1부터) */
    @Column(name = "slot", nullable = false)
    private int slot;

    /** 이 날까지 이어서 온 날 수 (1부터) */
    @Column(name = "streak", nullable = false)
    private int streak;

    /** 칸의 잉크 */
    @Column(name = "ink", nullable = false)
    private int ink;

    /** 이어서 온 덤 */
    @Column(name = "bonus", nullable = false)
    private int bonus;

    /** 그때의 attendance.json version */
    @Column(name = "card_version", nullable = false)
    private int cardVersion;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
