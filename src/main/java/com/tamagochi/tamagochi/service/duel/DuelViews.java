package com.tamagochi.tamagochi.service.duel;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** 듀얼 API 의 응답 모양 (duel-live-api-note.md 와 같다) */
public final class DuelViews {

    private DuelViews() {}

    /** GET /api/duel/me: canDuel=false 면 why 가 EGG 또는 NO_PET */
    public record Profile(boolean canDuel, String why, Pet pet, List<String> lineage, List<Form> forms, Grow grow) {}

    /** 지금 값. grown 은 프론트 DuelStage (0 낙서 · 1 스케치 · 2 완성작, 알 null). nextInk 는 지금 잉크 칸(다음 진화에 쓰일 잉크) */
    public record Pet(String id, String stage, Integer grown, int level, int might, int weightDg, int strength, int satiety,
                      String faction, boolean legendGlow, String nextInk) {}

    /**
     * 모습 하나. recorded=false(inkSource NONE)면 기록이 없는 모습이라 나머지가 모두 null ("잉크 없음"으로 본다)
     */
    public record Form(String stage, int duelStage, boolean recorded, String inkSource, String how, LocalDateTime evolvedAt,
                       Ink ink, Slots slots, At at, GrowSum growUntil, Double effectRoll, Double effectPick) {}

    /** 쓰인 잉크 하나: 등급 · 구역은 진화하던 때의 기록, family · body 는 지금 잉크 표 */
    public record Ink(String id, String grade, String family, String region, String body) {}

    public record Slots(String main, String family1, String family2) {}

    /** 진화 직전 값 */
    public record At(int level, int might, int weightDg, int strength, int satiety, String faction,
                     boolean legendGlowBefore, int championTier, int sparWins, int sparLosses) {}

    public record GrowSum(int hunts, int trainings, int meats, int pills) {}

    public record Grow(int days, LocalDate since, int hunts, int trainings, int meats, int pills,
                       int starveSpells, long starveMinutes, int exhaustSpells, long exhaustMinutes,
                       LocalDateTime lastHuntAt, LocalDateTime lastTrainAt, LocalDateTime lastMeatAt, LocalDateTime lastPillAt) {}

    /** GET · PUT /api/duel/bag */
    public record Bag(String petId, List<String> pockets, String plan, boolean saved, LocalDateTime updatedAt) {}

    /**
     * 사람끼리 한 판 (duel-pvp-api-note.md 2장: 판 보기 · 광장 1대1의 duelMatch). you 는 내가 match.sides 의 몇 번째인지,
     * match 는 받는 사람 기준으로 상대 가방을 가린 것 (규칙이 바뀌어 다시 계산할 수 없으면 null, replayable=false)
     */
    public record MatchView(long matchId, String kind, int you, String rule, LocalDateTime createdAt, Foe foe, boolean won,
                            MatchResult result, boolean replayable, com.tamagochi.tamagochi.domain.duel.engine.DuelMatchView.Match match) {}

    /** 상대: 광장 닉네임 · 끄적이 이름 */
    public record Foe(String nickname, String petName) {}

    /** 기록한 결과: winner 0 · 1 (match.sides 번호), life [0번, 1번] 판정 값 그대로 */
    public record MatchResult(int winner, int turns, int[] life) {}
}
