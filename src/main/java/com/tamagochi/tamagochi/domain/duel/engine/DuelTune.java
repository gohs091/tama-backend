package com.tamagochi.tamagochi.domain.duel.engine;

public record DuelTune(int rebuyPct, int loseMem, int freeSteps, boolean slotLock, int maxArms, boolean freeEvo) {

    public static final DuelTune NONE = new DuelTune(100, 0, 0, false, 0, false);
    public static final DuelTune DRAFT = new DuelTune(100, 0, 0, true, 3, true);

    boolean none() {
        return rebuyPct == 100 && loseMem == 0 && freeSteps == 0 && !slotLock && maxArms == 0 && !freeEvo;
    }

    boolean rebuy() {
        return rebuyPct != 100 || freeSteps != 0;
    }

    public boolean locked(int slot, int stage) {
        return slotLock && ((slot == 3 && stage >= 1) || (slot == 4 && stage >= 2));
    }
}
