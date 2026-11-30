package com.tamagochi.tamagochi.domain.sticker;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 봉지 쿠폰을 얻은 기록 (한 번에 한 줄): 광장 사냥 · 첫 선물 · 관리자.
 * 광장 쿠폰의 하루 상한을 여기서 센다. ref 는 고유하다 (첫 선물은 starter-{유저} 라 두 번 주지 않는다).
 */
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

    /** 받은 쿠폰 수 */
    @Column(name = "coupons", nullable = false)
    private int coupons;

    @Enumerated(EnumType.STRING)
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.VARCHAR)   // MySQL enum(...) 칸이 아니라 varchar: 값이 늘어도 ddl-auto update 가 칸을 못 넓히는 일이 없게
    @Column(name = "reason", nullable = false, length = 10)
    private PackGrantReason reason;

    @Column(name = "ref", nullable = false, length = 120)
    private String ref;

    /** 광장에서 떨어졌으면 그 적 */
    @Column(name = "enemy", length = 40)
    private String enemy;

    /** 광장에서 떨어졌으면 그날(한국 날짜) 그 사람이 잡은 몇 마리째인가 (서버가 켜진 뒤부터 센다) */
    @Column(name = "kill_no")
    private Integer killNo;

    /** 받은 뒤 그 봉지의 쿠폰 수 */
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
