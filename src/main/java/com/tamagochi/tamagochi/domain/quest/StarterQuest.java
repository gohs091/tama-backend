package com.tamagochi.tamagochi.domain.quest;

import java.util.Arrays;

public enum StarterQuest {
    CARE("care", 20, false),
    TRAIN("train", 30, false),
    CLEAN("clean", 20, false),
    SLEEP("sleep", 20, false),
    BAG("bag", 20, true),
    FARM("farm", 30, false),
    ROOM("room", 30, false),
    EVOLVE("evolve", 100, false),
    MEET("meet", 30, false);

    public final String id;
    public final int reward;
    public final boolean clientReported;

    StarterQuest(String id, int reward, boolean clientReported) {
        this.id = id;
        this.reward = reward;
        this.clientReported = clientReported;
    }

    public int order() {
        return ordinal() + 1;
    }

    public static StarterQuest of(String id) {
        String wanted = id == null ? "" : id.strip();
        return Arrays.stream(values()).filter(q -> q.id.equalsIgnoreCase(wanted)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("없는 퀘스트예요."));
    }
}
