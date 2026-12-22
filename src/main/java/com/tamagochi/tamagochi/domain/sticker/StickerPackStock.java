package com.tamagochi.tamagochi.domain.sticker;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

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

    @Column(name = "coupons", nullable = false)
    private int coupons;

    @Column(name = "since_top", nullable = false)
    private int sinceTop;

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
