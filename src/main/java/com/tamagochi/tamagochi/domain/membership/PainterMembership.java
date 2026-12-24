package com.tamagochi.tamagochi.domain.membership;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "painter_membership", indexes = @Index(name = "idx_painter_user", columnList = "user_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PainterMembership {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "order_id", nullable = false, unique = true, length = 100)
    private String orderId;

    @Column(nullable = false, length = 100)
    private String sku;

    @Column(nullable = false, length = 30)
    private String status;

    @Column(nullable = false)
    private boolean accessGranted;

    private LocalDateTime expiresAt;

    private boolean autoRenew;

    private LocalDateTime revokedAt;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    public static PainterMembership start(Long userId, String orderId, String sku, LocalDateTime now, LocalDateTime expiresAt) {
        PainterMembership m = new PainterMembership();
        m.userId = userId;
        m.orderId = orderId;
        m.sku = sku;
        m.status = "ACTIVE";
        m.accessGranted = true;
        m.expiresAt = expiresAt;
        m.autoRenew = true;
        m.createdAt = now;
        m.updatedAt = now;
        return m;
    }

    public boolean isAccessible(LocalDateTime now) {
        if (revokedAt != null || !accessGranted) return false;
        return expiresAt == null || now.isBefore(expiresAt);
    }

    public void apply(String status, boolean accessGranted, LocalDateTime expiresAt, boolean autoRenew, LocalDateTime now) {
        this.status = status;
        this.accessGranted = accessGranted;
        if (expiresAt != null) this.expiresAt = expiresAt;
        this.autoRenew = autoRenew;
        if ("REVOKED".equals(status) && this.revokedAt == null) this.revokedAt = now;
        this.updatedAt = now;
    }
}
