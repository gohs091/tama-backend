package com.tamagochi.tamagochi.domain.sticker;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "sticker_pack_grant",
        uniqueConstraints = @UniqueConstraint(name = "uk_sticker_pack_grant_ref", columnNames = {"ref"}),
        indexes = @Index(name = "idx_sticker_pack_grant_user", columnList = "user_id, reason, created_at"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StickerPackGrant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "pack_id", nullable = false, length = 40)
    private String packId;

    @Column(name = "coupons", nullable = false)
    private int coupons;

    @Enumerated(EnumType.STRING)
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.VARCHAR)
    @Column(name = "reason", nullable = false, length = 10)
    private PackGrantReason reason;

    @Column(name = "ref", nullable = false, length = 120)
    private String ref;

    @Column(name = "enemy", length = 40)
    private String enemy;

    @Column(name = "kill_no")
    private Integer killNo;

    @Column(name = "coupons_after", nullable = false)
    private int couponsAfter;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public StickerPackGrant(Long userId, String packId, int coupons, PackGrantReason reason, String ref, String enemy,
                            Integer killNo, int couponsAfter, Instant createdAt) {
        this.killNo = killNo;
        this.couponsAfter = couponsAfter;
        this.userId = userId;
        this.packId = packId;
        this.coupons = coupons;
        this.reason = reason;
        this.ref = ref;
        this.enemy = enemy;
        this.createdAt = createdAt;
    }
}
