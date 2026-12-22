package com.tamagochi.tamagochi.service.draft;

import com.tamagochi.tamagochi.domain.draft.DraftRules;
import com.tamagochi.tamagochi.domain.duel.engine.DuelManual;
import com.tamagochi.tamagochi.domain.duel.engine.DuelMatchView;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public final class DraftViews {

    private DraftViews() {}

    public record Today(LocalDate day, boolean canPlay, String why, int runsLeft, Run run, Last last, Rule rule) {}

    public record Rule(int picks, int maxWins, int maxLosses, List<DraftRules.Reward> rewards) {}

    public record Last(LocalDate day, int wins, int losses, int ink, int redInk) {}

    public record Run(long runId, LocalDate day, String status, List<String> picks, Offer offer, List<String> record, int wins, int losses,
                      Long gameId, RunReward reward, Me me) {}

    public record Offer(int n, String tier, List<String> cards) {}

    public record RunReward(int ink, int redInk, boolean claimed) {}

    public record Me(Integer grown) {}

    public record Game(long gameId, long runId, int no, Foe foe, int k, boolean done, Boolean won, DuelMatchView.Match match,
                       DuelManual.Now now, List<DuelManual.Event> events, Run run) {}

    public record Foe(String nickname, String petName, Integer grown, List<Look> looks, LocalDateTime madeAt, int wins) {}

    public record Look(String image, String facing) {}

    public record RewardResult(long runId, int ink, int redInk, boolean already) {}
}
