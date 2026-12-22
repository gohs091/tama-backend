package com.tamagochi.tamagochi.domain.tamagotchi;

import com.tamagochi.tamagochi.domain.user.User;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.time.LocalDateTime;

@Entity
@Table(name = "training_session", indexes = @Index(name = "idx_training_session_user", columnList = "user_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TrainingSession {
    public static final Duration MIN_ELAPSED = Duration.ofSeconds(5);
    public static final Duration MAX_ELAPSED = Duration.ofMinutes(2);

    @Id
    @Column(length = 36)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false)
    private LocalDateTime startedAt;

    private LocalDateTime usedAt;

    @Column(name = "enemy_key", length = 20)
    private String enemyKey;
    @Column(name = "enemy_level")
    private Integer enemyLevel;
    @Column(name = "enemy_might")
    private Integer enemyMight;
    @Column(name = "enemy_taps")
    private Integer enemyTaps;
    @Column(name = "enemy_condition")
    private Integer enemyCondition;
    @Column(name = "enemy_luck")
    private Integer enemyLuck;
    @Column(name = "my_luck")
    private Integer myLuck;

    public boolean hasEnemy() {
        return enemyKey != null;
    }

    public void setEnemy(BattleRules.Enemy enemy) {
        this.enemyKey = enemy.key();
        this.enemyLevel = enemy.level();
        this.enemyMight = enemy.might();
        this.enemyTaps = enemy.taps();
        this.enemyCondition = enemy.condition();
        this.enemyLuck = enemy.luckPermille();
        this.myLuck = BattleRules.randomLuckPermille();
    }

    public void rematch(TrainingSession previous) {
        setEnemy(new BattleRules.Enemy(previous.enemyKey, previous.enemyLevel, previous.enemyMight,
                previous.enemyTaps, previous.enemyCondition, BattleRules.randomLuckPermille()));
    }

    public TrainingSession(String id, User user, LocalDateTime startedAt) {
        this.id = id;
        this.user = user;
        this.startedAt = startedAt;
    }

    public boolean isUsed() {
        return usedAt != null;
    }

    public boolean isExpired(LocalDateTime now) {
        return Duration.between(startedAt, now).compareTo(MAX_ELAPSED) > 0;
    }

    public void use(LocalDateTime now) {
        if (isUsed()) {
            throw new IllegalStateException("이미 결과를 제출한 트레이닝이에요.");
        }
        Duration elapsed = Duration.between(startedAt, now);
        if (elapsed.compareTo(MIN_ELAPSED) < 0) {
            throw new IllegalStateException("트레이닝이 아직 끝나지 않았어요.");
        }
        if (elapsed.compareTo(MAX_ELAPSED) > 0) {
            throw new IllegalStateException("트레이닝 시간이 지났어요. 다시 시작해 주세요.");
        }
        this.usedAt = now;
    }
}
