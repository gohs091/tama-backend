package com.tamagochi.tamagochi.domain.friend;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 친구 한 줄 (나 → 친구). 친구는 서로라서 맺을 때 두 줄(가 → 나, 나 → 가)을 같이 넣는다: "내 친구들"을 한쪽 칸으로만 읽는다.
 * 초대 주소로 들어오면 그 주소를 보낸 사람과 맺어진다 (2026-12-17 주인: "광장은 불특정 다수, 여기는 지인끼리").
 */
@Entity
@Table(name = "friendship", uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "friend_user_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Friendship {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "friend_user_id", nullable = false)
    private Long friendUserId;

    @Column(nullable = false)
    private Instant createdAt;

    public Friendship(Long userId, Long friendUserId) {
        this.userId = userId;
        this.friendUserId = friendUserId;
        this.createdAt = Instant.now();
    }
}
