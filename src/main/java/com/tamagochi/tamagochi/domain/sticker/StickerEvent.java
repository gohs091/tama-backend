package com.tamagochi.tamagochi.domain.sticker;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "sticker_event",
        indexes = {
                @Index(name = "idx_sticker_event_type", columnList = "type, created_at"),
                @Index(name = "idx_sticker_event_user", columnList = "user_id, created_at")
        })
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StickerEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.VARCHAR)
    @Column(name = "type", nullable = false, length = 20)
    private StickerEventType type;

    @Column(name = "pack_id", length = 40)
    private String packId;

    @Column(name = "sticker_id", length = 40)
    private String stickerId;

    @Column(name = "amount")
    private Integer amount;

    @Column(name = "detail", length = 20)
    private String detail;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public StickerEvent(Long userId, StickerEventType type, String packId, String stickerId, Integer amount, String detail, Instant createdAt) {
        this.userId = userId;
        this.type = type;
        this.packId = packId;
        this.stickerId = stickerId;
        this.amount = amount;
        this.detail = detail;
        this.createdAt = createdAt;
    }
}
