package com.tamagochi.tamagochi.domain.economy;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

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

    @Column(name = "stamp_date", nullable = false)
    private LocalDate stampDate;

    @Column(name = "slot", nullable = false)
    private int slot;

    @Column(name = "streak", nullable = false)
    private int streak;

    @Column(name = "ink", nullable = false)
    private int ink;

    @Column(name = "bonus", nullable = false)
    private int bonus;

    @Column(name = "card_version", nullable = false)
    private int cardVersion;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
