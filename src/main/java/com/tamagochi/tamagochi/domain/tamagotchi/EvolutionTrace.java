package com.tamagochi.tamagochi.domain.tamagotchi;

public record EvolutionTrace(
        EvolutionStage from, EvolutionStage to, String petPublicId,
        String inkMain, String inkFamily1, String inkFamily2,
        int level, int exp, int stageStartLevel, int zoneStart, int zoneEnd, boolean inZone, boolean overdue,
        int might, int weightDg, int strength, int satiety, int poopCount, int feedCount, String faction,
        boolean legendGlow, int championTier, int sparWins, int sparLosses) {
    public enum How { HATCH, MANUAL, AUTO, FORCED }

    public How how() {
        if (from == EvolutionStage.EGG) return How.HATCH;
        if (overdue) return How.AUTO;
        if (inZone) return How.MANUAL;
        return How.FORCED;
    }

    public String inkUsed() {
        return inkMain != null ? inkMain : inkFamily1;
    }
}
