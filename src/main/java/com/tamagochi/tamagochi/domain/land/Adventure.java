package com.tamagochi.tamagochi.domain.land;

import com.tamagochi.tamagochi.domain.user.User;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "adventure")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Adventure {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Version
    private Long version;

    private String regionId;
    private Instant startedAt;
    private boolean running;
    private boolean bonus;
    private int exploredAtStart;
    private LocalDate lastStartDate;

    private int lastMinutes;
    private int lastNetInk;
    @Enumerated(EnumType.STRING)
    private AdventureRules.EndReason lastEndReason;

    public Adventure(User user) {
        this.user = user;
    }

    public void start(String regionId, Instant now, LocalDate today, int exploredAtStart) {
        this.bonus = !today.equals(this.lastStartDate);
        this.regionId = regionId;
        this.startedAt = now;
        this.running = true;
        this.exploredAtStart = exploredAtStart;
        this.lastStartDate = today;
    }

    public void finish(int minutes, int netInk, AdventureRules.EndReason reason) {
        this.running = false;
        this.lastMinutes = minutes;
        this.lastNetInk = netInk;
        this.lastEndReason = reason;
    }
}
