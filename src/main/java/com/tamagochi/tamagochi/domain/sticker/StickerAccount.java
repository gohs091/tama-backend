package com.tamagochi.tamagochi.domain.sticker;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 사람마다 하나: 별가루. 스티커 쪽을 바꾸는 모든 일(뜯기 · 바꾸기 · 첫 선물 · 광장 덤)은 이 줄을 먼저 잠가서
 * (SELECT … FOR UPDATE) 같은 사람의 일이 한 줄로 선다 (쿠폰 · 별가루 · 천장 세기가 겹쳐 쓰이지 않게).
 */
@Entity
@Table(name = "sticker_account")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StickerAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, unique = true)
    private Long userId;

    /** 별가루 */
    @Column(name = "dust", nullable = false)
    private int dust;

    @Version
    private Long version;

    public StickerAccount(Long userId) {
        this.userId = userId;
    }

    public void addDust(int amount) {
        if (amount < 0) throw new IllegalArgumentException("별가루는 더하기만 해요");
        dust += amount;
    }

    public void spendDust(int amount) {
        if (amount < 0 || dust < amount) throw new IllegalStateException("별가루가 모자라요.");
        dust -= amount;
    }
}
