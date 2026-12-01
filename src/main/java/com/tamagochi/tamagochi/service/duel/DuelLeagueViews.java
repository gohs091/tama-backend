package com.tamagochi.tamagochi.service.duel;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** 매일 대회 API 의 응답 모양 (duel-pvp-api-note.md 4장과 같다) */
public final class DuelLeagueViews {

    private DuelLeagueViews() {}

    /**
     * 오늘 대회 (GET /api/duel/league/today, 신청 · 취소의 응답): 지금 신청을 받는 대회(내가 신청해 둔 대회가 있으면 그것).
     * leagueId 는 아직 아무도 신청하지 않았으면 null. canEnter · need 는 지금 끄적이 + 가방으로 나갈 수 있는지. recent 는 내가 신청했던 지난 대회 (새것부터)
     */
    public record LeagueToday(LocalDate day, int round, Long leagueId, String status, int cap, int count, LocalDateTime startsAt,
                              boolean entered, boolean canEnter, String need, List<LeagueRecent> recent) {}

    /** 내가 신청했던 대회 하나: status RUNNING · DONE · CANCELLED(reason TOO_FEW) · FAILED, rank 내 마지막 순위, dropped 출발 때 내가 빠진 까닭, prize 내가 우승해 받은(받을) 보상 (아니면 null) */
    public record LeagueRecent(long leagueId, LocalDate day, int round, String status, String reason, Integer entrants, Integer rank,
                               String dropped, LocalDateTime startedAt, LeaguePrize prize) {}

    /** 대회 결과 (GET /api/duel/league/result). me 는 이 대회 안의 내 번호 (안 나갔으면 null), prize 우승 보상 */
    public record LeagueResult(long leagueId, LocalDate day, int round, String status, String reason, LocalDateTime startedAt,
                               LocalDateTime finishedAt, LeagueFormat format, Integer entrants, Integer me, List<LeaguePlayer> players,
                               List<LeagueGameView> games, List<Long> myMatches, LeaguePrize prize) {}

    /**
     * 우승 보상: winner 우승자의 대회 안 번호, ink 검은 잉크 · redInk 붉은 잉크, state PAID(줬다) · PENDING(곧 준다) · SKIPPED(받는 사람 · 지갑이 없어 못 줌).
     * 보상이 없던 대회(끝나지 않았거나 열리지 않음)는 prize 가 null
     */
    public record LeaguePrize(Integer winner, int ink, int redInk, String state) {}

    /** kind FINAL_ONLY · ROUND_ROBIN · SWISS, 스위스 판 수, 결선에 오르는 수 */
    public record LeagueFormat(String kind, Integer swissRounds, Integer cut) {}

    /** 참가자 하나 (순위 순). wins · losses · byes · diff · swissRank 는 예선(스위스 · 리그) 성적, seed 는 결선 시드 (못 올랐으면 0) */
    public record LeaguePlayer(int no, String nickname, String petName, Integer grown, Integer rank, int wins, int losses, int byes, int diff,
                               int swissRank, int seed, boolean me) {}

    /**
     * 지난 결승 다시 보기 (GET /api/duel/league/final/latest, final-replay-api-note.md): 판 보기(DuelViews.MatchView)와 같은 이름 · 같은 꼴의 칸에 둘을 더했다.
     * you 는 우승자 쪽(won 은 늘 true), foe 는 준우승자, player 는 you 쪽 사람 (foe 와 같은 꼴). match 는 두 쪽 가방을 다 가렸다 (그 판에서 켜진 계책만).
     * league 는 어느 대회의 어느 판인지
     */
    public record PublicFinal(long matchId, String kind, int you, String rule, LocalDateTime createdAt, DuelViews.Foe foe, boolean won,
                              DuelViews.MatchResult result, boolean replayable,
                              com.tamagochi.tamagochi.domain.duel.engine.DuelMatchView.Match match,
                              DuelViews.Foe player, FinalOf league) {}

    /** 결승이 나온 대회: 날 · 회차 · 인원 · 진행 방식, stage FINAL(결선 마지막 판) · LEAGUE(3 ~ 4명 리그라 결선이 없어 1위와 2위가 맞붙은 판) */
    public record FinalOf(long leagueId, LocalDate day, int round, Integer entrants, String format, String stage, LocalDateTime finishedAt) {}

    /** 대진 한 줄 (a · b · winner 는 참가자 번호, b null 은 부전승). life 는 화면 하트 [a, b] */
    public record LeagueGameView(String stage, int round, int table, Integer a, Integer b, Integer winner, Long matchId, int[] life) {}
}
