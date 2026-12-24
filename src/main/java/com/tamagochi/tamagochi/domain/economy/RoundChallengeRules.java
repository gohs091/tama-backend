package com.tamagochi.tamagochi.domain.economy;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Duration;
import java.util.Set;

import static com.tamagochi.tamagochi.domain.economy.EconomyJson.*;

public record RoundChallengeRules(int rounds, int inkBase, int inkPerRound, int clearBonus, int dailyCap,
                                  int minSecondsPerRound, int maxRunSeconds) {

    static final String RESOURCE = "/economy/round-challenge.json";

    public static RoundChallengeRules load() {
        return parse(read(RESOURCE));
    }

    static RoundChallengeRules parse(JsonNode root) {
        String file = "economy/round-challenge.json";
        requireObject(root, file);
        requireKnownFields(root, Set.of("rounds", "inkBase", "inkPerRound", "clearBonus", "dailyCap", "minSecondsPerRound", "maxRunSeconds"), file);
        RoundChallengeRules rules = new RoundChallengeRules(
                positiveInt(root, "rounds", file),
                nonNegativeInt(root, "inkBase", file),
                nonNegativeInt(root, "inkPerRound", file),
                nonNegativeInt(root, "clearBonus", file),
                nonNegativeInt(root, "dailyCap", file),
                nonNegativeInt(root, "minSecondsPerRound", file),
                positiveInt(root, "maxRunSeconds", file));
        if (rules.minElapsed(rules.rounds()).compareTo(rules.maxElapsed()) >= 0) {
            throw new IllegalStateException(file + " 의 maxRunSeconds 는 모든 라운드를 깨는 최소 시간보다 길어야 해요");
        }
        return rules;
    }

    public boolean validRounds(Integer cleared) {
        return cleared != null && cleared >= 0 && cleared <= rounds;
    }

    public int roundInk(int cleared) {
        return inkBase * cleared + inkPerRound * cleared * (cleared + 1) / 2;
    }

    public int ink(int cleared) {
        return cleared == rounds ? roundInk(cleared) + clearBonus : roundInk(cleared);
    }

    public int grant(int earned, int todayInk) {
        return Math.max(0, Math.min(earned, dailyCap - todayInk));
    }

    public Duration minElapsed(int cleared) {
        return Duration.ofSeconds((long) minSecondsPerRound * cleared);
    }

    public Duration maxElapsed() {
        return Duration.ofSeconds(maxRunSeconds);
    }
}
