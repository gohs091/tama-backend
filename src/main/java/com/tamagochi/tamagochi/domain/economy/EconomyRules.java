package com.tamagochi.tamagochi.domain.economy;

public record EconomyRules(int huntPouchPerKill, int huntPouchCap, int huntPouchAdMultiplier,
                           int huntDrainEvery, int huntLightKillsPerDay, int huntPainterDoubleKillsPerDay,
                           int sparLightCost, int sparLightRoundsPerDay,
                           int sparRescuePerDay, int sparRescueWinInk, int sparRescueLoseInk,
                           boolean attendanceEnabled, boolean questEnabled) {
    public static final int DEFAULT_POUCH_PER_KILL = 5;
    public static final int DEFAULT_POUCH_CAP = 100;
    public static final int DEFAULT_POUCH_AD_MULTIPLIER = 3;
    public static final int DEFAULT_DRAIN_EVERY = 5;
    public static final int LEGACY_SPAR_COST = 10;
    public static final int DEFAULT_RESCUE_PER_DAY = 20;
    public static final int DEFAULT_RESCUE_WIN_INK = 30;
    public static final int DEFAULT_RESCUE_LOSE_INK = 5;

    public EconomyRules {
        if (huntPouchPerKill < 0 || huntPouchPerKill > 1000) throw new IllegalArgumentException("economy.hunt.pouch-per-kill 는 0~1000: " + huntPouchPerKill);
        if (huntPouchCap < 1 || huntPouchCap > 100_000) throw new IllegalArgumentException("economy.hunt.pouch-cap 는 1~100000: " + huntPouchCap);
        if (huntPouchAdMultiplier < 1 || huntPouchAdMultiplier > 10) throw new IllegalArgumentException("economy.hunt.pouch-ad-multiplier 는 1~10: " + huntPouchAdMultiplier);
        if (huntDrainEvery < 1 || huntDrainEvery > 100) throw new IllegalArgumentException("economy.hunt.drain-every 는 1~100: " + huntDrainEvery);
        if (huntLightKillsPerDay < 0) throw new IllegalArgumentException("economy.hunt.light-kills-per-day 는 0 이상: " + huntLightKillsPerDay);
        if (huntPainterDoubleKillsPerDay < -1) throw new IllegalArgumentException("economy.hunt.painter-double-kills-per-day 는 -1 이상: " + huntPainterDoubleKillsPerDay);
        if (sparLightCost < 0 || sparLightCost > LEGACY_SPAR_COST) throw new IllegalArgumentException("economy.spar.light-cost 는 0~10: " + sparLightCost);
        if (sparLightRoundsPerDay < 0) throw new IllegalArgumentException("economy.spar.light-rounds-per-day 는 0 이상: " + sparLightRoundsPerDay);
        if (sparRescuePerDay < 0) throw new IllegalArgumentException("economy.spar.rescue-per-day 는 0 이상: " + sparRescuePerDay);
        if (sparRescueWinInk < 0 || sparRescueWinInk > 1000) throw new IllegalArgumentException("economy.spar.rescue-win-ink 는 0~1000: " + sparRescueWinInk);
        if (sparRescueLoseInk < 0 || sparRescueLoseInk > 1000) throw new IllegalArgumentException("economy.spar.rescue-lose-ink 는 0~1000: " + sparRescueLoseInk);
    }

    public static EconomyRules legacy() {
        return new EconomyRules(DEFAULT_POUCH_PER_KILL, DEFAULT_POUCH_CAP, DEFAULT_POUCH_AD_MULTIPLIER,
                DEFAULT_DRAIN_EVERY, 0, -1, LEGACY_SPAR_COST, 0,
                DEFAULT_RESCUE_PER_DAY, DEFAULT_RESCUE_WIN_INK, DEFAULT_RESCUE_LOSE_INK, false, false);
    }

    public boolean huntLightOn() {
        return huntLightKillsPerDay > 0;
    }

    public boolean sparLightOn() {
        return sparLightRoundsPerDay > 0;
    }

    public boolean lightHunt(int n) {
        return n >= 1 && n <= huntLightKillsPerDay;
    }

    public int huntCost(int n, int legacyCost) {
        if (!lightHunt(n)) return legacyCost;
        return n % huntDrainEvery == 0 ? legacyCost : 0;
    }

    public boolean huntPainterDouble(int n, boolean painter) {
        if (!painter) return false;
        int cap = huntPainterDoubleKillsPerDay;
        return !lightHunt(n) || cap < 0 || n <= cap;
    }

    public int huntPouchInk(int n, boolean painter) {
        return huntPainterDouble(n, painter) ? huntPouchPerKill * 2 : huntPouchPerKill;
    }

    public int sparCost(int n) {
        return n >= 1 && n <= sparLightRoundsPerDay ? sparLightCost : LEGACY_SPAR_COST;
    }

    public int rescueLeft(int sparsDone) {
        return Math.max(0, sparRescuePerDay - sparsDone);
    }

    public boolean rescue(int n) {
        return sparRescuePerDay > 0 && n <= sparRescuePerDay;
    }

    public int rescueInk(int n, boolean win) {
        if (!rescue(n)) return 0;
        return win ? sparRescueWinInk : sparRescueLoseInk;
    }
}
