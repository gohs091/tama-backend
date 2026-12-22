package com.tamagochi.tamagochi.domain.sticker;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "sticker_pack_card",
        indexes = {
                @Index(name = "idx_sticker_pack_card_pack", columnList = "pack_id, pack_version, created_at"),
                @Index(name = "idx_sticker_pack_card_user", columnList = "user_id, created_at")
        })
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StickerPackCard {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "open_id", nullable = false)
    private Long openId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "pack_id", nullable = false, length = 40)
    private String packId;

    @Column(name = "pack_version", nullable = false)
    private int packVersion;

    @Enumerated(EnumType.STRING)
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.VARCHAR)
    @Column(name = "pay", nullable = false, length = 10)
    private PackPay pay;

    @Column(name = "slot", nullable = false)
    private int slot;

    @Column(name = "sticker_id", nullable = false, length = 40)
    private String stickerId;

    @Enumerated(EnumType.STRING)
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.VARCHAR)
    @Column(name = "tier", nullable = false, length = 10)
    private StickerTier tier;

    @Column(name = "is_new", nullable = false)
    private boolean fresh;

    @Column(name = "dust", nullable = false)
    private int dust;

    @Column(name = "pity", nullable = false)
    private boolean pity;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public StickerPackCard(Long openId, Long userId, String packId, int packVersion, PackPay pay, int slot, String stickerId,
                           StickerTier tier, boolean fresh, int dust, boolean pity, Instant createdAt) {
        this.openId = openId;
        this.userId = userId;
        this.packId = packId;
        this.packVersion = packVersion;
        this.pay = pay;
        this.slot = slot;
        this.stickerId = stickerId;
        this.tier = tier;
        this.fresh = fresh;
        this.dust = dust;
        this.pity = pity;
        this.createdAt = createdAt;
    }
}
