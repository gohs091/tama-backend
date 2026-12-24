package com.tamagochi.tamagochi.domain.spar;

import com.tamagochi.tamagochi.domain.land.LandCatalog;

import java.util.List;

public record SparFragment(String inkId, String emoji, String name, LandCatalog.Grade grade, String familyName,
                           int count, int need, List<String> regionIds, int enemyCount, List<Source> enemies,
                           String homeRegionId) {
    public record Source(String name, String faction, int minLevel, int maxLevel, boolean boss) {
    }

    public static final int MAX_SOURCES = 3;

    public static SparFragment of(LandCatalog.Ink ink, int count) {
        List<SparRoster.Enemy> droppers = SparRoster.droppersOf(ink.id());
        String familyName = LandCatalog.family(ink.family()).map(LandCatalog.Family::name).orElse(null);
        return new SparFragment(ink.id(), ink.emoji(), ink.name(), ink.grade(), familyName, count, SparDropRules.need(ink.grade()),
                SparRoster.factionsOf(ink.id()), droppers.size(),
                droppers.stream().limit(MAX_SOURCES)
                        .map(e -> new Source(e.name(), e.faction(), e.minLevel(), e.maxLevel(), e.boss())).toList(),
                LandCatalog.homeRegion(ink.id()).orElse(null));
    }
}
