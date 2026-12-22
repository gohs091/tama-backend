package com.tamagochi.tamagochi.domain.plaza;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "plaza_mute")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PlazaMute {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "muted_until", nullable = false)
    private Instant until;

    public PlazaMute(Long userId, Instant until) {
        this.userId = userId;
        this.until = until;
    }
}
