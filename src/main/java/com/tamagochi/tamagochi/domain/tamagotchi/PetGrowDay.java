package com.tamagochi.tamagochi.domain.tamagotchi;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 끄적이 하나의 하루(한국 날짜) "키운 방향" 원재료: 그날 광장에서 잡은 마리 수, 트레이닝 판 수, 먹인 고기 · 알약 수와 각각의 마지막 시각,
 * 그날 끝난 굶주림(포만감 0) · 기운 없음(파워 0) 구간의 길이. 카드 듀얼에서 타입을 정할 세 스탯(위력 · 날쌤 · 무게)을
 * 나중에 어떤 규칙으로든 계산할 수 있게 숫자만 남긴다 (PetGrowRecorder). 감소 · 바닥 같은 규칙은 여기 없다.
 *
 * 하루 단위 한 줄이라 누적은 합으로, 마지막 시각은 가장 늦은 날의 값으로 구한다.
 * 굶주림 · 기운 없음 구간은 먹이 · 알약 · 도시락으로 끝난 날에 통째로 더한다 (여러 날에 걸쳐도 끝난 날 하나에).
 * 아직 끝나지 않은 구간은 tamagotchi.hungry_started_at · strength_empty_since 가 시작 시각을 갖고 있다.
 * 같은 끄적이의 누적 먹인 횟수(feed_count) · 스파링 전적(spar_wins/losses)은 tamagotchi 에 이미 있어 여기 두지 않는다.
 */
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

    /** 한국 날짜 */
    @Column(name = "grow_date", nullable = false)
    private LocalDate growDate;

    /** 광장에서 잡은 마리 수 */
    @Column(name = "hunts", nullable = false)
    private int hunts;
    /** 트레이닝(스파링) 판 수 */
    @Column(name = "trainings", nullable = false)
    private int trainings;
    /** 먹인 고기 수 (한 판만큼 회복은 먹인 개수만큼) */
    @Column(name = "meats", nullable = false)
    private int meats;
    /** 먹인 알약 수 */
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

    /** 그날 끝난 굶주림(포만감 0) 구간 수와 길이(분) */
    @Column(name = "starve_spells", nullable = false)
    private int starveSpells;
    @Column(name = "starve_minutes", nullable = false)
    private long starveMinutes;
    /** 그날 끝난 기운 없음(파워 0) 구간 수와 길이(분) */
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

    /** 모아 둔 몫을 더한다. 마지막 시각은 늦은 쪽을 남긴다 */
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
