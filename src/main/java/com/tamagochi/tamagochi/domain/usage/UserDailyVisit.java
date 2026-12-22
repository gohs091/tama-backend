package com.tamagochi.tamagochi.domain.usage;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "user_daily_visit",
        uniqueConstraints = @UniqueConstraint(name = "uk_user_daily_visit", columnNames = {"user_id", "visit_date"}),
        indexes = @Index(name = "idx_user_daily_visit_date", columnList = "visit_date"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserDailyVisit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "visit_date", nullable = false)
    private LocalDate visitDate;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public UserDailyVisit(Long userId, LocalDate visitDate, LocalDateTime createdAt) {
        this.userId = userId;
        this.visitDate = visitDate;
        this.createdAt = createdAt;
    }
}
