package com.tamagochi.tamagochi.domain.plaza;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "plaza_report")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PlazaReport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "reporter_id", nullable = false)
    private Long reporterId;

    @Column(name = "target_id", nullable = false)
    private Long targetId;

    @Column(name = "reason", nullable = false, length = 16)
    private String why;

    @Column(name = "chat_lines", columnDefinition = "TEXT")
    private String lines;

    @Column(name = "room_key", length = 16)
    private String roomKey;

    @Column(nullable = false)
    private Instant createdAt;

    public PlazaReport(Long reporterId, Long targetId, String why, String lines, String roomKey) {
        this.reporterId = reporterId;
        this.targetId = targetId;
        this.why = why;
        this.lines = lines;
        this.roomKey = roomKey;
        this.createdAt = Instant.now();
    }
}
