package com.tamagochi.tamagochi.domain.sticker;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "sticker_stock",
        uniqueConstraints = @UniqueConstraint(name = "uk_sticker_stock", columnNames = {"user_id", "sticker_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StickerStock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "sticker_id", nullable = false, length = 40)
    private String stickerId;

    @Column(name = "owned_at", nullable = false)
    private Instant ownedAt;

    @Enumerated(EnumType.STRING)
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.VARCHAR)
    @Column(name = "source", nullable = false, length = 10)
    private StickerSource source;

    @Column(name = "extra", nullable = false)
    private int extra;

    @Column(name = "ref", length = 120)
    private String ref;

    public StickerStock(Long userId, String stickerId, StickerSource source, String ref, Instant ownedAt) {
        this.userId = userId;
        this.stickerId = stickerId;
        this.source = source;
        this.ref = ref;
        this.ownedAt = ownedAt;
    }

    public void addExtra() {
        extra++;
    }
}
