package com.tamagochi.tamagochi.service.duel;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public final class DuelLeagueViews {

    private DuelLeagueViews() {}

    public record LeagueToday(LocalDate day, int round, Long leagueId, String status, int cap, int count, LocalDateTime startsAt,
                              boolean entered, boolean canEnter, String need, List<LeagueRecent> recent) {}

    public record LeagueRecent(long leagueId, LocalDate day, int round, String status, String reason, Integer entrants, Integer rank,
                               String dropped, LocalDateTime startedAt, LeaguePrize prize) {}

    public record LeagueResult(long leagueId, LocalDate day, int round, String status, String reason, LocalDateTime startedAt,
                               LocalDateTime finishedAt, LeagueFormat format, Integer entrants, Integer me, List<LeaguePlayer> players,
                               List<LeagueGameView> games, List<Long> myMatches, LeaguePrize prize) {}

    public record LeaguePrize(Integer winner, int ink, int redInk, String state) {}

    public record LeagueFormat(String kind, Integer swissRounds, Integer cut) {}

    public record LeaguePlayer(int no, String nickname, String petName, Integer grown, Integer rank, int wins, int losses, int byes, int diff,
                               int swissRank, int seed, boolean me) {}

    public record PublicFinal(long matchId, String kind, int you, String rule, LocalDateTime createdAt, DuelViews.Foe foe, boolean won,
                              DuelViews.MatchResult result, boolean replayable,
                              com.tamagochi.tamagochi.domain.duel.engine.DuelMatchView.Match match,
                              DuelViews.Foe player, FinalOf league) {}

    public record FinalOf(long leagueId, LocalDate day, int round, Integer entrants, String format, String stage, LocalDateTime finishedAt) {}

    public record LeagueGameView(String stage, int round, int table, Integer a, Integer b, Integer winner, Long matchId, int[] life) {}
}
