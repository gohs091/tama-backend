package com.tamagochi.tamagochi.domain.sticker;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 나온 스티커 한 장의 기록 (한 장에 한 줄). sticker_pack_open 의 result(JSON)와 같은 내용을 SQL 로 세기 쉽게 펼친 것이다:
 * 실제로 나온 등급 · 스티커 비율이 표의 확률과 맞는지(판 번호마다), 새것과 겹친 것, 천장으로 나온 장, 값(pay)마다를 센다.
 * 봉지를 뜯을 때와 같은 트랜잭션에서 적는다. 광장에서 그대로 떨어진 스티커도 pay = HUNT 로 한 줄.
 */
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

    /** sticker_pack_open.id */
    @Column(name = "open_id", nullable = false)
    private Long openId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "pack_id", nullable = false, length = 40)
    private String packId;

    @Column(name = "pack_version", nullable = false)
    private int packVersion;

    @Enumerated(EnumType.STRING)
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.VARCHAR)   // MySQL enum(...) 칸이 아니라 varchar: 값이 늘어도 ddl-auto update 가 칸을 못 넓히는 일이 없게
    @Column(name = "pay", nullable = false, length = 10)
    private PackPay pay;

    /** 봉지 안에서 몇 번째 장인가 (1부터) */
    @Column(name = "slot", nullable = false)
    private int slot;

    @Column(name = "sticker_id", nullable = false, length = 40)
    private String stickerId;

    @Enumerated(EnumType.STRING)
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.VARCHAR)   // MySQL enum(...) 칸이 아니라 varchar: 값이 늘어도 ddl-auto update 가 칸을 못 넓히는 일이 없게
    @Column(name = "tier", nullable = false, length = 10)
    private StickerTier tier;

    /** 처음 얻었나 (false 면 겹쳐서 별가루가 됐다) */
    @Column(name = "is_new", nullable = false)
    private boolean fresh;

    /** 겹쳐서 받은 별가루 */
    @Column(name = "dust", nullable = false)
    private int dust;

    /** 천장으로 고른 장인가 */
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
