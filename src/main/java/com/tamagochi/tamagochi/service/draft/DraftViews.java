package com.tamagochi.tamagochi.service.draft;

import com.tamagochi.tamagochi.domain.draft.DraftRules;
import com.tamagochi.tamagochi.domain.duel.engine.DuelManual;
import com.tamagochi.tamagochi.domain.duel.engine.DuelMatchView;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** 오늘의 드래프트 API 의 응답 모양 (draft-api-note.md 와 같다) */
public final class DraftViews {

    private DraftViews() {}

    /** GET today */
    public record Today(LocalDate day, boolean canPlay, String why, int runsLeft, Run run, Last last, Rule rule) {}

    public record Rule(int picks, int maxWins, int maxLosses, List<DraftRules.Reward> rewards) {}

    /** 가장 최근에 끝난 런 */
    public record Last(LocalDate day, int wins, int losses, int ink, int redInk) {}

    /** status: PICKING · READY · PLAYING · DONE */
    public record Run(long runId, LocalDate day, String status, List<String> picks, Offer offer, List<String> record, int wins, int losses,
                      Long gameId, RunReward reward, Me me) {}

    /** 지금 칸(n)에 서버가 낸 세 장 (같은 등급) */
    public record Offer(int n, String tier, List<String> cards) {}

    public record RunReward(int ink, int redInk, boolean claimed) {}

    public record Me(Integer grown) {}

    /** 한 판 (직접 두기). match 는 끝난 턴까지 · 상대 가방 가림, now 는 내 차례에 멈춘 곳 (끝났으면 null), events 는 방금 둔 수부터의 일 */
    public record Game(long gameId, long runId, int no, Foe foe, int k, boolean done, Boolean won, DuelMatchView.Match match,
                       DuelManual.Now now, List<DuelManual.Event> events, Run run) {}

    /** 상대: 닉네임 · 끄적이 · 키운 단계 · 모습 그림 셋 · 가방을 짠 때 · 그 사람 런의 지금 승수 (가방은 숨김) */
    public record Foe(String nickname, String petName, Integer grown, List<Look> looks, LocalDateTime madeAt, int wins) {}

    public record Look(String image, String facing) {}

    /** 보상 받기 */
    public record RewardResult(long runId, int ink, int redInk, boolean already) {}
}
