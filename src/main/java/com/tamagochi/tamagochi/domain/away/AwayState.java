package com.tamagochi.tamagochi.domain.away;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "away_state", uniqueConstraints = @UniqueConstraint(name = "uk_away_state_user", columnNames = "user_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AwayState {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "pet_public_id", length = 32)
    private String petPublicId;

    @Column(name = "story_day")
    private LocalDate day;

    @Column(name = "story_json", columnDefinition = "TEXT")
    private String storyJson;

    @Column(name = "seen", nullable = false)
    private boolean seen;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public static AwayState blank(Long userId, LocalDateTime now) {
        AwayState s = new AwayState();
        s.userId = userId;
        s.seen = true;
        s.createdAt = now;
        s.updatedAt = now;
        return s;
    }

    public void start(String petPublicId, LocalDate today, LocalDateTime now) {
        this.petPublicId = petPublicId;
        this.day = today;
        this.storyJson = null;
        this.seen = true;
        this.updatedAt = now;
    }

    public void fill(LocalDate day, String storyJson, LocalDateTime now) {
        this.day = day;
        this.storyJson = storyJson;
        this.seen = false;
        this.updatedAt = now;
    }

    public void markSeen(LocalDateTime now) {
        this.seen = true;
        this.updatedAt = now;
    }
}
