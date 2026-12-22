package com.tamagochi.tamagochi.domain.tower;

import com.tamagochi.tamagochi.domain.user.User;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "tower_inventory")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TowerInventory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(name = "data", nullable = false, columnDefinition = "TEXT")
    private String data = "{}";

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Version
    private Long version;

    public TowerInventory(User user) {
        this.user = user;
    }

    public void replace(String json, LocalDateTime now) {
        this.data = json;
        this.updatedAt = now;
    }
}
