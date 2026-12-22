package com.tamagochi.tamagochi.domain.sticker;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "sticker_pack_open",
        uniqueConstraints = @UniqueConstraint(name = "uk_sticker_pack_open_req", columnNames = {"user_id", "request_id", "seq"}),
        indexes = @Index(name = "idx_sticker_pack_open_user", columnList = "user_id, pay, created_at"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StickerPackOpen {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "pack_id", nullable = false, length = 40)
    private String packId;

    @Column(name = "pack_version", nullable = false)
    private int packVersion;

    @Column(name = "request_id", nullable = false, length = 64)
    private String requestId;

    @Column(name = "seq", nullable = false)
    private int seq;

    @Enumerated(EnumType.STRING)
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.VARCHAR)
    @Column(name = "pay", nullable = false, length = 10)
    private PackPay pay;

    @Column(name = "price", nullable = false)
    private int price;

    @Column(name = "result", nullable = false, length = 1000)
    private String result;

    @Column(name = "pity", nullable = false)
    private boolean pity;

    @Column(name = "dust", nullable = false)
    private int dust;

    @Column(name = "batch", nullable = false)
    private int batch;

    @Column(name = "owned_after", nullable = false)
    private int ownedAfter;

    @Column(name = "pay_ref", length = 100)
    private String payRef;

    @Column(name = "enemy", length = 40)
    private String enemy;

    @Column(name = "kill_no")
    private Integer killNo;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public StickerPackOpen(Long userId, String packId, int packVersion, String requestId, int seq, PackPay pay, int price,
                           String result, boolean pity, int dust, int batch, int ownedAfter, String payRef, String enemy,
                           Integer killNo, Instant createdAt) {
        this.batch = batch;
        this.ownedAfter = ownedAfter;
        this.payRef = payRef;
        this.enemy = enemy;
        this.killNo = killNo;
        this.userId = userId;
        this.packId = packId;
        this.packVersion = packVersion;
        this.requestId = requestId;
        this.seq = seq;
        this.pay = pay;
        this.price = price;
        this.result = result;
        this.pity = pity;
        this.dust = dust;
        this.createdAt = createdAt;
    }
}
