package com.tamagochi.tamagochi.service.duel;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public final class DuelViews {

    private DuelViews() {}

    public record Profile(boolean canDuel, String why, Pet pet, List<String> lineage, List<Form> forms, Grow grow) {}

    public record Pet(String id, String stage, Integer grown, int level, int might, int weightDg, int strength, int satiety,
                      String faction, boolean legendGlow, String nextInk) {}

    public record Form(String stage, int duelStage, boolean recorded, String inkSource, String how, LocalDateTime evolvedAt,
                       Ink ink, Slots slots, At at, GrowSum growUntil, Double effectRoll, Double effectPick) {}

    public record Ink(String id, String grade, String family, String region, String body) {}

    public record Slots(String main, String family1, String family2) {}

    public record At(int level, int might, int weightDg, int strength, int satiety, String faction,
                     boolean legendGlowBefore, int championTier, int sparWins, int sparLosses) {}

    public record GrowSum(int hunts, int trainings, int meats, int pills) {}

    public record Grow(int days, LocalDate since, int hunts, int trainings, int meats, int pills,
                       int starveSpells, long starveMinutes, int exhaustSpells, long exhaustMinutes,
                       LocalDateTime lastHuntAt, LocalDateTime lastTrainAt, LocalDateTime lastMeatAt, LocalDateTime lastPillAt) {}

    public record Bag(String petId, List<String> pockets, String plan, boolean saved, LocalDateTime updatedAt) {}

    public record MatchView(long matchId, String kind, int you, String rule, LocalDateTime createdAt, Foe foe, boolean won,
                            MatchResult result, boolean replayable, com.tamagochi.tamagochi.domain.duel.engine.DuelMatchView.Match match) {}

    public record Foe(String nickname, String petName) {}

    public record MatchResult(int winner, int turns, int[] life) {}
}
