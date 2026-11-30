package com.tamagochi.tamagochi.domain.sticker;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 스티커 사건 한 줄 (StickerEventType): 첫 선물 · 절반 · 전부 · 별가루로 바꾸기(서버) 와 화면 사건(앱).
 * 유저는 내부 번호(user_id)로만 남고 화면 글자는 남기지 않는다.
 */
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
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.VARCHAR)   // MySQL enum(...) 칸이 아니라 varchar: 값이 늘어도 ddl-auto update 가 칸을 못 넓히는 일이 없게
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
