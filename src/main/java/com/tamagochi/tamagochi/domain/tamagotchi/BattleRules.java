package com.tamagochi.tamagochi.domain.tamagotchi;

import com.tamagochi.tamagochi.domain.spar.SparRoster;

import java.util.concurrent.ThreadLocalRandom;

public final class BattleRules {

    public static final int MIGHT_BASE = 20;
    public static final int TAPS_FOR_MAX = 40;
    public static final double TAP_MUL_MIN = 0.85;
    public static final double TAP_MUL_RANGE = 0.30;
    public static final double COND_MUL_MIN = 0.90;
    public static final double COND_MUL_RANGE = 0.20;
    public static final double LUCK_MIN = 0.90;
    public static final double LUCK_RANGE = 0.20;

    public static final double ENEMY_MIGHT_SPREAD = 0.15;
    public static final int ENEMY_TAPS_MIN = 15;
    public static final int ENEMY_TAPS_MAX = 40;
    public static final int ENEMY_COND_MIN = 40;

    public static final int WIN_EXP_BONUS_PERCENT = 50;

    public static final int CHAMPION_MIN_GAMES = 30;
    public static final int CHAMPION_WIN_PERCENT = 60;
    public static final int CHAMPION_MIGHT_BONUS = 15;
    public static final int GRAND_CHAMPION_MIN_GAMES = 100;
    public static final int GRAND_CHAMPION_WIN_PERCENT = 80;
    public static final int GRAND_CHAMPION_MIGHT_BONUS = 30;

    public static int championTier(int wins, int losses) {
        int games = wins + losses;
        if (games <= 0) return 0;
        int percent = wins * 100 / games;
        if (games >= GRAND_CHAMPION_MIN_GAMES && percent >= GRAND_CHAMPION_WIN_PERCENT) return 2;
        if (games >= CHAMPION_MIN_GAMES && percent >= CHAMPION_WIN_PERCENT) return 1;
        return 0;
    }

    public static int championMightBonus(int tier) {
        return tier >= 2 ? GRAND_CHAMPION_MIGHT_BONUS : tier == 1 ? CHAMPION_MIGHT_BONUS : 0;
    }

    private BattleRules() {
    }

    public static double tapMul(int taps) {
        return TAP_MUL_MIN + TAP_MUL_RANGE * Math.min(Math.max(taps, 0), TAPS_FOR_MAX) / TAPS_FOR_MAX;
    }

    public static double conditionMul(int condition) {
        return COND_MUL_MIN + COND_MUL_RANGE * Math.min(Math.max(condition, 0), 100) / 100.0;
    }

    public static double power(int might, int taps, int condition, int luckPermille) {
        return (MIGHT_BASE + Math.max(might, 0)) * tapMul(taps) * conditionMul(condition) * (luckPermille / 1000.0);
    }

    public static int randomLuckPermille() {
        return (int) Math.round((LUCK_MIN + ThreadLocalRandom.current().nextDouble() * LUCK_RANGE) * 1000);
    }

    public static Enemy randomEnemy(int myLevel, int myMight) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        double spread = 1 - ENEMY_MIGHT_SPREAD + r.nextDouble() * ENEMY_MIGHT_SPREAD * 2;
        return new Enemy(
                SparRoster.pick(myLevel, r).id(),
                Math.max(1, myLevel + r.nextInt(-1, 2)),
                (int) Math.round(myMight * spread),
                r.nextInt(ENEMY_TAPS_MIN, ENEMY_TAPS_MAX + 1),
                r.nextInt(ENEMY_COND_MIN, 101),
                randomLuckPermille());
    }

    public record Enemy(String key, int level, int might, int taps, int condition, int luckPermille) {
    }
}
