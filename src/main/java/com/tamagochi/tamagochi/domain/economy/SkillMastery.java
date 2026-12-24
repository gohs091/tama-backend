package com.tamagochi.tamagochi.domain.economy;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

@Entity
@Table(name = "skill_mastery")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SkillMastery {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "levels", nullable = false, length = 300)
    private String levels;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public SkillMastery(Long userId) {
        this.userId = userId;
        this.levels = "";
    }

    public Map<String, Integer> levelMap() {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (levels.isEmpty()) return out;
        for (String part : levels.split(",")) {
            int at = part.indexOf(':');
            out.put(part.substring(0, at), Integer.parseInt(part.substring(at + 1)));
        }
        return out;
    }

    public void raise(String skill, int level, LocalDateTime now) {
        Map<String, Integer> map = levelMap();
        map.put(skill, level);
        this.levels = map.entrySet().stream().map(e -> e.getKey() + ":" + e.getValue()).collect(Collectors.joining(","));
        this.updatedAt = now;
    }
}
