package com.tamagochi.tamagochi.domain.economy;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Duration;
import java.util.Set;

import static com.tamagochi.tamagochi.domain.economy.EconomyJson.*;

public record RoundChallengeRules(int rounds, int hearts, int inkBase, int inkPerRound, int clearBonus, int dailyCap,
                                  int adBonusMin, int adDailyLimit,
                                  int minSecondsPerRound, int maxRunSeconds) {

    static final String RESOURCE = "/economy/round-challenge.json";

    public static RoundChallengeRules load() {
        return parse(read(RESOURCE));
    }

    static RoundChallengeRules parse(JsonNode root) {
        String file = "economy/round-challenge.json";
        requireObject(root, file);
        requireKnownFields(root, Set.of("rounds", "hearts", "inkBase", "inkPerRound", "clearBonus", "dailyCap",
                "adBonusMin", "adDailyLimit", "minSecondsPerRound", "maxRunSeconds"), file);
        RoundChallengeRules rules = new RoundChallengeRules(
                positiveInt(root, "rounds", file),
                positiveInt(root, "hearts", file),
                nonNegativeInt(root, "inkBase", file),
                nonNegativeInt(root, "inkPerRound", file),
                nonNegativeInt(root, "clearBonus", file),
                nonNegativeInt(root, "dailyCap", file),
                positiveInt(root, "adBonusMin", file),
                nonNegativeInt(root, "adDailyLimit", file),
                nonNegativeInt(root, "minSecondsPerRound", file),
                positiveInt(root, "maxRunSeconds", file));
        if (rules.minElapsed(rules.rounds()).compareTo(rules.maxElapsed()) >= 0) {
            throw new IllegalStateException(file + " 의 maxRunSeconds 는 모든 라운드를 깨는 최소 시간보다 길어야 해요");
        }
        if (rules.hearts() > rules.rounds()) throw new IllegalStateException(file + " 의 hearts 는 rounds 보다 클 수 없어요");
        return rules;
    }

    public boolean validRounds(Integer cleared) {
        return cleared != null && cleared >= 0 && cleared <= rounds;
    }

    public int roundInk(int cleared) {
        return inkBase * cleared + inkPerRound * cleared * (cleared + 1) / 2;
    }

    public boolean survived(int cleared, boolean clear) {
        return cleared == rounds || (clear && cleared >= rounds - (hearts - 1));
    }

    public int ink(int cleared, boolean clear) {
        return survived(cleared, clear) ? roundInk(cleared) + clearBonus : roundInk(cleared);
    }

    public int adBonus(int runEarned) {
        return Math.max(runEarned, adBonusMin);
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
