package com.tamagochi.tamagochi.domain.quest;

import com.tamagochi.tamagochi.domain.user.User;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "starter_quest_progress",
        uniqueConstraints = @UniqueConstraint(name = "uk_starter_quest_user_quest", columnNames = {"user_id", "quest"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StarterQuestProgress {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "quest", nullable = false, length = 32)
    private String quest;

    @Column(name = "done_at")
    private Instant doneAt;

    @Column(name = "claimed_at")
    private Instant claimedAt;

    @Column(name = "backfilled", nullable = false)
    private boolean backfilled;

    public boolean isDone() {
        return doneAt != null;
    }

    public boolean isClaimed() {
        return claimedAt != null;
    }
}
