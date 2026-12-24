package com.tamagochi.tamagochi.domain.land;

public final class AdventureRules {

    private AdventureRules() {}

    public static final int MAX_MINUTES = 4 * 60;
    public static final int RESERVE_INK = 20;

    static final int BONUS_SECONDS = 180;
    static final int BONUS_STEP_SECONDS = 20;
    static final int BONUS_INK = 2;
    static final int STEADY_UNTIL_MINUTES = 30;

    public static int pickedInk(int seconds, boolean bonus) {
        if (seconds <= 0) return 0;
        int minutes = seconds / 60;
        int ink = 0;
        if (bonus) {
            ink += BONUS_INK * (Math.min(seconds, BONUS_SECONDS) / BONUS_STEP_SECONDS);
        }
        int steadyFrom = bonus ? BONUS_SECONDS / 60 : 0;
        ink += Math.max(0, Math.min(minutes, STEADY_UNTIL_MINUTES) - steadyFrom);
        if (minutes > STEADY_UNTIL_MINUTES) {
            ink += minutes / 2 - STEADY_UNTIL_MINUTES / 2;
        }
        return ink;
    }

    public static int spentInk(int minutes, int exploredAtStart) {
        int ink = 0;
        for (int m = 1; m <= minutes; m++) {
            ink += LandCatalog.costPerMinute(exploredAtStart + m - 1);
        }
        return ink;
    }

    public enum EndReason { STOPPED, TIME_UP, LOW_INK, COMPLETE }

    public record Progress(int minutes, EndReason ended) {}

    public static Progress progress(int elapsedSeconds, int exploredAtStart, int regionTotalMinutes,
                                    boolean bonus, int balanceWithoutAdventure) {
        int elapsedMinutes = Math.max(0, elapsedSeconds) / 60;
        int spent = 0;
        for (int m = 1; m <= Math.min(elapsedMinutes, MAX_MINUTES); m++) {
            int cost = LandCatalog.costPerMinute(exploredAtStart + m - 1);
            int balance = balanceWithoutAdventure + pickedInk(m * 60, bonus) - spent - cost;
            if (balance < RESERVE_INK) return new Progress(m - 1, EndReason.LOW_INK);
            spent += cost;
            if (exploredAtStart + m >= regionTotalMinutes) return new Progress(m, EndReason.COMPLETE);
        }
        if (elapsedMinutes >= MAX_MINUTES) return new Progress(MAX_MINUTES, EndReason.TIME_UP);
        return new Progress(elapsedMinutes, null);
    }

    public static boolean canAfford(int balance, int exploredAtStart) {
        return balance - LandCatalog.costPerMinute(exploredAtStart) >= RESERVE_INK;
    }
}
