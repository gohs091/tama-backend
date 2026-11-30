package com.tamagochi.tamagochi.domain.economy;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 받은 잉크 퀘스트 보상 하나에 한 줄. period 는 오늘의 퀘스트면 그 날짜(2026-12-01), 주간이면 그 주 월요일의 날짜.
 * 줄은 INSERT IGNORE 쿼리로만 만든다 — 바뀐 줄 수가 1이면 내가 받은 것이다.
 */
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

    /** quests.json 의 id */
    @Column(name = "quest_id", nullable = false, length = 32)
    private String questId;

    /** 오늘의 퀘스트는 그 날짜, 주간은 그 주 월요일의 날짜 (yyyy-MM-dd) */
    @Column(name = "period", nullable = false, length = 10)
    private String period;

    /** 받은 잉크 */
    @Column(name = "ink", nullable = false)
    private int ink;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
