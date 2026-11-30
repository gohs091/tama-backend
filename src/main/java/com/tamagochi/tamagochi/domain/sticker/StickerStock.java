package com.tamagochi.tamagochi.domain.sticker;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 가진 스티커 한 장 (사람 · 스티커마다 한 줄). 한 번 얻은 스티커는 줄지 않는다. 같은 스티커 여러 장은 뜻이 없어서
 * 겹쳐 나온 것은 별가루가 되고 extra 에 횟수만 센다. ref 는 처음 얻게 한 요청(봉지 뜯기 · 바꾸기의 멱등 키).
 */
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
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.VARCHAR)   // MySQL enum(...) 칸이 아니라 varchar: 값이 늘어도 ddl-auto update 가 칸을 못 넓히는 일이 없게
    @Column(name = "source", nullable = false, length = 10)
    private StickerSource source;

    /** 겹쳐 나와 별가루가 된 횟수 */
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
