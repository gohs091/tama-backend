package com.tamagochi.tamagochi.domain.sticker;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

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
