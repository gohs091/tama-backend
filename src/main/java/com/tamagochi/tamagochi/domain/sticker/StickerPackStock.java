package com.tamagochi.tamagochi.domain.sticker;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 사람 · 봉지마다 한 줄: 봉지 쿠폰 수(coupons), 뜯은 수(opened), 천장 세기(sinceTop: 천장 등급 없이 연달아 뜯은 봉지 수).
 * 잉크 · 붉은 잉크 · 쿠폰 어느 것으로 뜯어도 같이 센다 (천장은 값과 상관없다). 광장에서 그대로 떨어진 스티커는 세지 않는다.
 */
@Entity
@Table(name = "sticker_pack_stock",
        uniqueConstraints = @UniqueConstraint(name = "uk_sticker_pack_stock", columnNames = {"user_id", "pack_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StickerPackStock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "pack_id", nullable = false, length = 40)
    private String packId;

    /** 봉지 쿠폰 (한 장에 한 봉지) */
    @Column(name = "coupons", nullable = false)
    private int coupons;

    /** 천장 세기 */
    @Column(name = "since_top", nullable = false)
    private int sinceTop;

    /** 뜯은 봉지 수 */
    @Column(name = "opened", nullable = false)
    private int opened;

    public StickerPackStock(Long userId, String packId) {
        this.userId = userId;
        this.packId = packId;
    }

    public void addCoupons(int n) {
        if (n < 0) throw new IllegalArgumentException("쿠폰은 더하기만 해요");
        coupons += n;
    }

    public void spendCoupons(int n) {
        if (n < 0 || coupons < n) throw new IllegalStateException("봉지 쿠폰이 모자라요.");
        coupons -= n;
    }

    public void opened(int nextSinceTop) {
        opened++;
        sinceTop = Math.max(0, nextSinceTop);
    }
}
