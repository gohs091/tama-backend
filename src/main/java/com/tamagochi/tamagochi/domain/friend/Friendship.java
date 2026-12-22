package com.tamagochi.tamagochi.domain.friend;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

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
