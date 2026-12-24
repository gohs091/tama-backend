package com.tamagochi.tamagochi.domain.user;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "nickname_history", indexes = {
        @Index(name = "idx_nickname_history_user", columnList = "user_id"),
        @Index(name = "idx_nickname_history_nickname", columnList = "nickname")
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NicknameHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(nullable = false, length = 40)
    private String nickname;

    @CreationTimestamp
    private LocalDateTime changedAt;

    public NicknameHistory(Long userId, String nickname) {
        this.userId = userId;
        this.nickname = nickname;
    }
}
