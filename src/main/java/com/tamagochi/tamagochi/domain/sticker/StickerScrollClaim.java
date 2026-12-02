package com.tamagochi.tamagochi.domain.sticker;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 받은 두루마리 보상 하나에 한 줄 (rank-collect-design.md 4.2). reward_id 는 duel/scroll-rewards.json 로 만든 id
 * (BASIC-half · BASIC-all · … · ALL). 사람 · 보상마다 한 줄뿐이라 두 번 받지 않는다.
 */
@Entity
@Table(name = "sticker_scroll_claim",
        uniqueConstraints = @UniqueConstraint(name = "uk_sticker_scroll_claim", columnNames = {"user_id", "reward_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StickerScrollClaim {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;
    @Column(name = "reward_id", nullable = false, length = 20)
    private String rewardId;
    @Column(name = "ink", nullable = false)
    private int ink;
    @Column(name = "red_ink", nullable = false)
    private int redInk;
    /** 받을 때 가진 장수 (기록) */
    @Column(name = "owned", nullable = false)
    private int owned;
    @Column(name = "claimed_at", nullable = false)
    private LocalDateTime claimedAt;

    public StickerScrollClaim(Long userId, String rewardId, int ink, int redInk, int owned, LocalDateTime claimedAt) {
        this.userId = userId;
        this.rewardId = rewardId;
        this.ink = ink;
        this.redInk = redInk;
        this.owned = owned;
        this.claimedAt = claimedAt;
    }
}
