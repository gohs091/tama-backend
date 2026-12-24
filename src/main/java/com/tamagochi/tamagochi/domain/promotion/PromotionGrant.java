package com.tamagochi.tamagochi.domain.promotion;

import com.tamagochi.tamagochi.domain.user.User;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "promotion_grant",
        uniqueConstraints = @UniqueConstraint(name = "uk_promotion_grant_session", columnNames = "training_session_id"),
        indexes = {
                @Index(name = "idx_promotion_grant_user_date", columnList = "user_id, grant_date"),
                @Index(name = "idx_promotion_grant_status", columnList = "status, updated_at")
        })
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PromotionGrant {
    public static final int MAX_ATTEMPTS = 5;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "training_session_id", nullable = false, length = 36)
    private String trainingSessionId;

    @Column(name = "grant_date", nullable = false)
    private LocalDate grantDate;

    @Column(nullable = false)
    private int clickCount;

    @Column(nullable = false)
    private int tier;

    @Column(nullable = false)
    private int amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PromotionGrantStatus status;

    @Column(length = 500)
    private String grantKey;

    @Column(nullable = false, columnDefinition = "integer default 0")
    private int attempts;

    @Column(length = 300)
    private String lastError;

    public static final String KIND_EVOLUTION = "EVOLUTION";
    @Column(name = "kind", length = 20)
    private String kind;

    public boolean isAdminTest() {
        return trainingSessionId != null && trainingSessionId.startsWith("admin-test-");
    }

    public boolean isEvolution() {
        return KIND_EVOLUTION.equals(this.kind);
    }

    public static PromotionGrant evolution(User user, String stage, LocalDate date, int seq, int amount) {
        PromotionGrant g = new PromotionGrant(user, evolutionMonthPrefix(stage, user.getId(), date) + seq, date, 0, 0, amount);
        g.kind = KIND_EVOLUTION;
        return g;
    }

    public static String shortRandomId() {
        return java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    public static PromotionGrant evolutionTest(User user, LocalDate date, int amount) {
        PromotionGrant g = new PromotionGrant(user, "admin-test-evo-" + shortRandomId(), date, 0, 0, amount);
        g.kind = KIND_EVOLUTION;
        return g;
    }

    public static String evolutionUserPrefix(String stage, Long userId) {
        return "evolution-" + stage + "-" + userId + "-";
    }

    public static String evolutionMonthPrefix(String stage, Long userId, LocalDate date) {
        return evolutionUserPrefix(stage, userId) + String.format("%d%02d", date.getYear(), date.getMonthValue()) + "-";
    }

    @CreationTimestamp
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public PromotionGrant(User user, String trainingSessionId, LocalDate grantDate,
                          int clickCount, int tier, int amount) {
        this.user = user;
        this.trainingSessionId = trainingSessionId;
        this.grantDate = grantDate;
        this.clickCount = clickCount;
        this.tier = tier;
        this.amount = amount;
        this.status = PromotionGrantStatus.RECORDED;
    }

    public void saveGrantKey(String key) {
        this.grantKey = key;
    }

    public void markPending() {
        this.status = PromotionGrantStatus.PENDING;
        this.lastError = null;
    }

    public void markGranted() {
        this.status = PromotionGrantStatus.GRANTED;
        this.lastError = null;
    }

    public void markFailed(String reason) {
        this.status = PromotionGrantStatus.FAILED;
        this.lastError = truncate(reason);
    }

    public void retryLater(String reason) {
        this.attempts++;
        this.lastError = truncate(reason);
        this.status = this.attempts >= MAX_ATTEMPTS ? PromotionGrantStatus.FAILED : PromotionGrantStatus.RECORDED;
    }

    private static String truncate(String s) {
        if (s == null) return null;
        return s.length() <= 300 ? s : s.substring(0, 300);
    }
}
