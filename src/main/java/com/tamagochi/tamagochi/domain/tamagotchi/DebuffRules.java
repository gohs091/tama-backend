package com.tamagochi.tamagochi.domain.tamagotchi;

import java.util.ArrayList;
import java.util.List;

public final class DebuffRules {
    public enum Debuff { HUNGRY, WEAK, DIRTY }

    public static final int HUNGRY_AT = 80;
    public static final int WEAK_BELOW = 20;
    public static final int DIRTY_AT = 5;
    public static final int DIRTY_EXP_PERCENT = 50;
    public static final int DIRTY_CONDITION_PENALTY = 20;

    private DebuffRules() {
    }

    public static boolean hungry(int hunger) {
        return hunger >= HUNGRY_AT;
    }

    public static boolean weak(int strength) {
        return strength < WEAK_BELOW;
    }

    public static boolean dirty(int poopCount) {
        return poopCount >= DIRTY_AT;
    }

    public static List<Debuff> of(int hunger, int strength, int poopCount) {
        List<Debuff> out = new ArrayList<>();
        if (hungry(hunger)) out.add(Debuff.HUNGRY);
        if (weak(strength)) out.add(Debuff.WEAK);
        if (dirty(poopCount)) out.add(Debuff.DIRTY);
        return out;
    }

    public static int trainingExp(int exp, int poopCount) {
        return dirty(poopCount) ? (exp * DIRTY_EXP_PERCENT + 99) / 100 : exp;
    }

    public static int sparCondition(int hunger, int strength, int poopCount) {
        int condition = ((100 - hunger) + strength) / 2;
        return Math.max(0, dirty(poopCount) ? condition - DIRTY_CONDITION_PENALTY : condition);
    }
}
