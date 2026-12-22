package com.tamagochi.tamagochi.controller.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.tamagochi.tamagochi.domain.land.LandCatalog;
import com.tamagochi.tamagochi.domain.spar.SparRoster;
import com.tamagochi.tamagochi.domain.tamagotchi.TrainingSession;
import com.tamagochi.tamagochi.service.storage.PetImageUrls;
import lombok.Builder;
import lombok.Getter;

import java.util.List;
import java.util.Optional;

@Getter
@Builder
public class TrainingStartResponse {
    private String sessionId;
    private long minSeconds;
    private Enemy enemy;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Integer rescueLeft;

    public record Enemy(String key, int level, int might, int taps, int condition,
                        String name, String faction, String power, boolean boss, String imageUrl, List<DropInk> drops,
                        String skill) {
    }

    public record DropInk(String id, String emoji, String name, String grade) {
    }

    public static TrainingStartResponse of(TrainingSession session, Integer rescueLeft) {
        SparRoster.Enemy e = SparRoster.find(session.getEnemyKey()).orElse(null);
        List<DropInk> drops = e == null ? List.of() : e.drops().stream()
                .map(LandCatalog::ink).flatMap(Optional::stream)
                .map(i -> new DropInk(i.id(), i.emoji(), i.name(), i.grade().name()))
                .toList();
        return TrainingStartResponse.builder()
                .sessionId(session.getId())
                .minSeconds(TrainingSession.MIN_ELAPSED.toSeconds())
                .enemy(new Enemy(session.getEnemyKey(), session.getEnemyLevel(), session.getEnemyMight(),
                        session.getEnemyTaps(), session.getEnemyCondition(),
                        e == null ? null : e.name(), e == null ? null : e.faction(), e == null ? null : e.power().name(),
                        e != null && e.boss(), e == null ? null : PetImageUrls.of(e.imageKey()), drops, e == null ? null : e.skill()))
                .rescueLeft(rescueLeft)
                .build();
    }
}
