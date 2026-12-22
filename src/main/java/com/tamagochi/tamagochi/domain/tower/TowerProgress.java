package com.tamagochi.tamagochi.domain.tower;

import com.tamagochi.tamagochi.domain.user.User;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "tower_progress")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TowerProgress {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(name = "highest_floor", nullable = false)
    private int highestFloor;

    @Column(name = "current_floor", nullable = false)
    private int currentFloor = TowerRules.FIRST_FLOOR;

    @Column(name = "current_map", nullable = false)
    private int currentMap = 1;

    @Column(name = "on_expedition", nullable = false)
    private boolean onExpedition;

    @Column(name = "departed_at")
    private LocalDateTime departedAt;

    @Column(name = "run_id", length = 36)
    private String runId;

    @Column(name = "map_entered_at")
    private LocalDateTime mapEnteredAt;

    @Column(name = "spent_date")
    private LocalDate spentDate;

    @Column(name = "spent_today", nullable = false)
    private int spentToday;

    @Version
    private Long version;

    public TowerProgress(User user) {
        this.user = user;
    }

    public int maxDepartFloor() {
        return Math.min(highestFloor + 1, TowerFloorCatalog.openFloorCap());
    }

    public void depart(int floor, LocalDateTime now, String runId) {
        this.currentFloor = floor;
        this.currentMap = 1;
        this.onExpedition = true;
        this.departedAt = now;
        this.runId = runId;
        this.mapEnteredAt = now;
    }

    public void endExpedition() {
        this.onExpedition = false;
        this.departedAt = null;
        this.runId = null;
        this.mapEnteredAt = null;
    }

    public Long secondsUntilClear(LocalDateTime now, int minMapSeconds) {
        if (!onExpedition) return null;
        if (mapEnteredAt == null || minMapSeconds <= 0) return 0L;
        long leftMillis = Duration.between(now, mapEnteredAt.plusSeconds(minMapSeconds)).toMillis();
        return leftMillis <= 0 ? 0L : (leftMillis + 999) / 1000;
    }

    public boolean expireIfTimedOut(LocalDateTime now) {
        if (!onExpedition) return false;
        if (departedAt == null) {
            departedAt = now;
            return false;
        }
        if (now.isBefore(deadline())) return false;
        endExpedition();
        return true;
    }

    public Long secondsLeft(LocalDateTime now) {
        if (!onExpedition) return null;
        if (departedAt == null) return TowerRules.EXPEDITION_TIMEOUT_MINUTES * 60L;
        return Math.max(0, Duration.between(now, deadline()).toSeconds());
    }

    private LocalDateTime deadline() {
        return departedAt.plusMinutes(TowerRules.EXPEDITION_TIMEOUT_MINUTES);
    }

    public int spentToday(LocalDate today) {
        return today.equals(spentDate) ? spentToday : 0;
    }

    public void addSpent(LocalDate today, int amount) {
        this.spentToday = spentToday(today) + Math.max(0, amount);
        this.spentDate = today;
    }

    public boolean justCleared(int floor, int map) {
        if (!onExpedition || departedAt == null || mapEnteredAt == null || !mapEnteredAt.isAfter(departedAt)) return false;
        if (currentMap > 1) return floor == currentFloor && map == currentMap - 1;
        return currentFloor > TowerRules.FIRST_FLOOR && floor == currentFloor - 1
                && map == TowerFloorCatalog.mapsPerFloor(floor);
    }

    public record Advance(boolean floorCleared, boolean firstClear, boolean topCleared) {}

    public Advance advance(LocalDateTime now) {
        if (currentMap < TowerFloorCatalog.mapsPerFloor(currentFloor)) {
            currentMap++;
            mapEnteredAt = now;
            return new Advance(false, false, false);
        }
        int cap = TowerFloorCatalog.openFloorCap();
        boolean first = currentFloor > highestFloor;
        if (first) highestFloor = Math.min(currentFloor, cap);
        if (currentFloor >= cap) {
            endExpedition();
            return new Advance(true, first, true);
        }
        currentFloor++;
        currentMap = 1;
        mapEnteredAt = now;
        return new Advance(true, first, false);
    }
}
