package com.tamagochi.tamagochi.domain.tamagotchi;

public enum TrainBlock {
    DEAD("dead", "다마고치가 죽었어요."),
    BATHING("away", "잉크통에 들어가 있어요. 꺼낸 뒤에 해 주세요."),
    ADVENTURING("away", "모험을 떠나 있어요. 돌아온 뒤에 해 주세요."),
    ASLEEP("asleep", "다마고치가 자고 있어요."),
    EGG("egg", "알 상태에서는 트레이닝할 수 없어요."),
    HUNGRY("hungry", "배가 너무 고파서 트레이닝할 수 없어요."),
    WEAK("weak", "스트렝스가 부족해서 트레이닝할 수 없어요.");

    private final String why;
    private final String message;

    TrainBlock(String why, String message) {
        this.why = why;
        this.message = message;
    }

    public String why() { return why; }

    public String message() { return message; }

    public static TrainBlock of(Tamagotchi t) {
        if (t.isDead()) return DEAD;
        if (t.isBathing()) return BATHING;
        if (t.isAdventuring()) return ADVENTURING;
        if (t.isSleeping()) return ASLEEP;
        if (t.getEvolutionStage() == EvolutionStage.EGG) return EGG;
        if (DebuffRules.hungry(t.getHunger())) return HUNGRY;
        if (DebuffRules.weak(t.getStrength())) return WEAK;
        return null;
    }
}
