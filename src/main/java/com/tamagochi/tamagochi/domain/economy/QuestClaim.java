package com.tamagochi.tamagochi.domain.economy;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "quest_claim",
        uniqueConstraints = @UniqueConstraint(name = "uk_quest_claim", columnNames = {"user_id", "quest_id", "period"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class QuestClaim {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "quest_id", nullable = false, length = 32)
    private String questId;

    @Column(name = "period", nullable = false, length = 10)
    private String period;

    @Column(name = "ink", nullable = false)
    private int ink;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
