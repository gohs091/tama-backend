package com.tamagochi.tamagochi.service.invasion;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.tamagochi.tamagochi.domain.battle.BattleSkill;
import com.tamagochi.tamagochi.domain.invasion.InvasionRules;

import java.util.List;
import java.util.Map;

public final class InvasionViews {

    private InvasionViews() {}

    public record QuestView(String id, String name, int value, int goal, int ink, boolean claimed) {}

    public record ResultView(String kind, boolean won, int ink, boolean card) {}

    public record PowerView(int stageBase, int digestPlus, int full, int base, String sick, long mendLeftSeconds) {}

    public record Home(String starter, int stage, List<InvasionRules.Card> cards, long nextAt, int wins, String dept, String deptId, String rank, int foeStage,
                       boolean canPostpone, String phase, List<InvasionRules.Card> offer, int stars, int gained, Map<String, Integer> passives,
                       List<QuestView> quests, boolean fighting, int granted, InvasionRules.PassiveRule passiveRule, PowerView power,
                       long bonusAt, boolean offerBonus, ResultView result, String notice, boolean bossBeaten, boolean freeDraw, int bossIn,
                       String skillRun, int winInk, boolean cornered, int cornerItemsBought, int cornerItemMax, int cornerItemPrice,
                       @JsonInclude(JsonInclude.Include.NON_NULL) Integer stolen,
                       Map<String, Integer> mastery, List<Integer> masteryCosts, String masteryLock) {}

    public record Mastered(Map<String, Integer> mastery, String masteryLock, int ink) {}

    public record Foe(String name, String deptId) {}

    public record Fight(Foe foe, String foeTag, int stage, int foeStage, List<Integer> base, List<InvasionRules.Card> cards, List<InvasionRules.FoeCard> foeCards,
                        int windowMs, int fullTaps, List<BattleSkill> skills, boolean sick, int fullBase, boolean bonus,
                        @JsonInclude(JsonInclude.Include.NON_NULL) List<InvasionRules.Act> acts) {}
}
