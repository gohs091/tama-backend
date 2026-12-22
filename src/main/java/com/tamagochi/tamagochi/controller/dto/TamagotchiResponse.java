package com.tamagochi.tamagochi.controller.dto;

import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionRules;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter
@Builder
public class TamagotchiResponse {
    private Long id;
    private String publicId;
    private String name;
    private String evolutionStage;
    private String faction;
    private int hunger;
    private int strength;
    private int poopCount;
    private boolean sleeping;
    private boolean sleepImageUnlocked;
    private java.util.List<String> sleepImageStages;
    private java.util.List<String> sleepImageRedoStages;
    private boolean sleepy;
    private int fatigue;
    private Long wakeInSeconds;
    private int sleepyStartHour;
    private boolean bathing;
    private boolean adventuring;
    private boolean hatchFree;
    private int hatchRedInk;
    private String hatchFreeBy;
    private LocalDateTime freeHatchAt;
    private Long freeHatchInSeconds;
    private int freeHatchAfterHours;
    private int sootheCount;
    private String soothedOn;
    private boolean dead;
    private java.util.List<String> debuffs;
    private int feedCount;
    private int evoGauge;
    private int evoGaugeMax;
    private int pendingEvoGain;
    private boolean evolutionReady;
    private int level;
    private int exp;
    private int expToNext;
    private int pendingExp;
    private int evolutionLevel;
    private boolean inEvolutionZone;
    private int evolutionEndLevel;
    private Integer evolveInk;
    private int weightDg;
    private int might;
    private int wins;
    private int losses;
    private int battleWins;
    private int battleLosses;
    private int championTier;
    private boolean legendGlow;
    private LocalDateTime lastFedAt;
    private String currentImageBase64;
    private String currentImageUrl;
    private boolean imageUploadEnabled;
    private com.tamagochi.tamagochi.domain.battle.BattleSkill skill;
    private String sketchImageUrl;
    private String starterId;
    private String ownDoodleId;
    private String facing;
    private boolean goddessBlessing;
    private String blessingName;

    public static TamagotchiResponse from(Tamagotchi tamagotchi) {
        return from(tamagotchi, LocalDateTime.now());
    }

    private static long secondsUntil(LocalDateTime now, LocalDateTime at) {
        long ms = java.time.Duration.between(now, at).toMillis();
        return ms <= 0 ? 0 : (ms + 999) / 1000;
    }

    public static TamagotchiResponse from(Tamagotchi tamagotchi, LocalDateTime now) {
        LocalDateTime freeHatchAt = tamagotchi.freeHatchAt();
        boolean egg = tamagotchi.getEvolutionStage() == com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage.EGG;
        String hatchFreeBy = !egg ? null
                : tamagotchi.isStarter() ? "STARTER"
                : tamagotchi.hatchFree() ? "FIRST_EGG"
                : tamagotchi.hatchFreeByWait(now) ? "WAITED"
                : null;
        return TamagotchiResponse.builder()
                .id(tamagotchi.getId())
                .publicId(tamagotchi.getPublicId())
                .name(tamagotchi.getName())
                .evolutionStage(tamagotchi.getEvolutionStage().name())
                .faction(tamagotchi.getFaction())
                .hunger(tamagotchi.getHunger())
                .strength(tamagotchi.getStrength())
                .poopCount(tamagotchi.getPoopCount())
                .sleeping(tamagotchi.isSleeping())
                .sleepImageUnlocked(tamagotchi.isSleepImageUnlocked())
                .sleepImageStages(tamagotchi.sleepImageStages())
                .sleepImageRedoStages(tamagotchi.sleepImageRedoStages())
                .sleepy(tamagotchi.isSleepy(LocalDateTime.now()))
                .fatigue((int) Math.round(tamagotchi.fatigue()))
                .wakeInSeconds(tamagotchi.wakeAt() == null ? null : Math.max(0, java.time.Duration.between(LocalDateTime.now(), tamagotchi.wakeAt()).toSeconds()))
                .sleepyStartHour(tamagotchi.sleepyStartHour())
                .bathing(tamagotchi.isBathing())
                .adventuring(tamagotchi.isAdventuring())
                .hatchFree(tamagotchi.hatchFree(now))
                .hatchRedInk(Tamagotchi.HATCH_RED_INK)
                .hatchFreeBy(hatchFreeBy)
                .freeHatchAt(freeHatchAt)
                .freeHatchInSeconds(freeHatchAt == null ? null : secondsUntil(now, freeHatchAt))
                .freeHatchAfterHours((int) Tamagotchi.freeHatchAfter().toHours())
                .dead(tamagotchi.isDead())
                .sootheCount(tamagotchi.soothes())
                .soothedOn(tamagotchi.getSoothedOn() == null ? null : tamagotchi.getSoothedOn().toString())
                .debuffs(tamagotchi.debuffs().stream().map(Enum::name).toList())
                .feedCount(tamagotchi.getFeedCount())
                .evoGauge(tamagotchi.legacyEvoGauge())
                .evoGaugeMax(EvolutionRules.gaugeMax(tamagotchi.getEvolutionStage()))
                .pendingEvoGain(tamagotchi.legacyPendingEvoGain())
                .evolutionReady(tamagotchi.isEvolutionReady())
                .level(tamagotchi.level())
                .exp(tamagotchi.exp())
                .expToNext(tamagotchi.expToNext())
                .pendingExp(tamagotchi.pendingExp())
                .evolutionLevel(tamagotchi.evolutionLevel())
                .inEvolutionZone(tamagotchi.isInEvolutionZone())
                .evolutionEndLevel(tamagotchi.evolutionEndLevel())
                .evolveInk(evolveInk(tamagotchi))
                .weightDg(tamagotchi.weightDg())
                .might(tamagotchi.might())
                .wins(tamagotchi.wins())
                .losses(tamagotchi.losses())
                .battleWins(tamagotchi.battleWins())
                .battleLosses(tamagotchi.battleLosses())
                .championTier(tamagotchi.championTier())
                .legendGlow(tamagotchi.legendGlow())
                .lastFedAt(tamagotchi.getLastFedAt())
                .currentImageBase64(tamagotchi.getCurrentImageBase64())
                .currentImageUrl(com.tamagochi.tamagochi.service.storage.PetImageUrls.of(tamagotchi.getCurrentImageKey()))
                .imageUploadEnabled(com.tamagochi.tamagochi.service.storage.PetImageUrls.uploadEnabled())
                .skill(com.tamagochi.tamagochi.service.battle.BattleSkillService.current(tamagotchi).orElse(null))
                .sketchImageUrl(com.tamagochi.tamagochi.service.storage.PetImageUrls.of(tamagotchi.getSketchImageKey()))
                .starterId(tamagotchi.getStarterId())
                .ownDoodleId(tamagotchi.getOwnDoodleId())
                .facing(tamagotchi.getCurrentFacing())
                .goddessBlessing(tamagotchi.hasGoddessBlessing())
                .blessingName(tamagotchi.hasGoddessBlessing() ? Tamagotchi.GODDESS_BLESSING_NAME : null)
                .build();
    }

    private static Integer evolveInk(Tamagotchi t) {
        var next = EvolutionRules.next(t.getEvolutionStage());
        boolean grows = next == com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage.CHILD || next == com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage.ADULT;
        return grows ? t.evolveInk(next) : null;
    }
}
