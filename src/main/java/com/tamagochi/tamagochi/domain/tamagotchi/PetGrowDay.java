package com.tamagochi.tamagochi.domain.tamagotchi;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "pet_grow_day",
        uniqueConstraints = @UniqueConstraint(name = "uk_pet_grow_day", columnNames = {"pet_public_id", "grow_date"}),
        indexes = @Index(name = "idx_pet_grow_day_user", columnList = "user_id, grow_date"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PetGrowDay {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "pet_public_id", nullable = false, length = 32)
    private String petPublicId;

    @Column(name = "grow_date", nullable = false)
    private LocalDate growDate;

    @Column(name = "hunts", nullable = false)
    private int hunts;
    @Column(name = "trainings", nullable = false)
    private int trainings;
    @Column(name = "meats", nullable = false)
    private int meats;
    @Column(name = "pills", nullable = false)
    private int pills;

    @Column(name = "last_hunt_at")
    private LocalDateTime lastHuntAt;
    @Column(name = "last_train_at")
    private LocalDateTime lastTrainAt;
    @Column(name = "last_meat_at")
    private LocalDateTime lastMeatAt;
    @Column(name = "last_pill_at")
    private LocalDateTime lastPillAt;

    @Column(name = "starve_spells", nullable = false)
    private int starveSpells;
    @Column(name = "starve_minutes", nullable = false)
    private long starveMinutes;
    @Column(name = "exhaust_spells", nullable = false)
    private int exhaustSpells;
    @Column(name = "exhaust_minutes", nullable = false)
    private long exhaustMinutes;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public PetGrowDay(Long userId, String petPublicId, LocalDate growDate, LocalDateTime now) {
        this.userId = userId;
        this.petPublicId = petPublicId;
        this.growDate = growDate;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void add(int hunts, int trainings, int meats, int pills,
                    LocalDateTime lastHuntAt, LocalDateTime lastTrainAt, LocalDateTime lastMeatAt, LocalDateTime lastPillAt,
                    int starveSpells, long starveMinutes, int exhaustSpells, long exhaustMinutes, LocalDateTime now) {
        this.hunts += hunts;
        this.trainings += trainings;
        this.meats += meats;
        this.pills += pills;
        this.lastHuntAt = later(this.lastHuntAt, lastHuntAt);
        this.lastTrainAt = later(this.lastTrainAt, lastTrainAt);
        this.lastMeatAt = later(this.lastMeatAt, lastMeatAt);
        this.lastPillAt = later(this.lastPillAt, lastPillAt);
        this.starveSpells += starveSpells;
        this.starveMinutes += starveMinutes;
        this.exhaustSpells += exhaustSpells;
        this.exhaustMinutes += exhaustMinutes;
        this.updatedAt = now;
    }

    private static LocalDateTime later(LocalDateTime a, LocalDateTime b) {
        if (a == null) return b;
        if (b == null) return a;
        return b.isAfter(a) ? b : a;
    }
}
