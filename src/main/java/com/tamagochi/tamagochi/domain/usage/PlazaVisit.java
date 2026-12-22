package com.tamagochi.tamagochi.domain.usage;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "plaza_visit", indexes = {
        @Index(name = "idx_plaza_visit_user", columnList = "user_id, entered_at"),
        @Index(name = "idx_plaza_visit_entered", columnList = "entered_at"),
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PlazaVisit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "kind", nullable = false, length = 4)
    private String kind;

    @Column(name = "entered_at", nullable = false)
    private LocalDateTime enteredAt;

    @Column(name = "left_at", nullable = false)
    private LocalDateTime leftAt;

    @Column(name = "kills", nullable = false)
    private int kills;

    @Column(name = "chats", nullable = false)
    private int chats;

    public PlazaVisit(Long userId, String kind, LocalDateTime enteredAt, LocalDateTime leftAt, int kills, int chats) {
        this.userId = userId;
        this.kind = kind;
        this.enteredAt = enteredAt;
        this.leftAt = leftAt;
        this.kills = kills;
        this.chats = chats;
    }
}
