package com.tamagochi.tamagochi.domain.duel.engine;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

public final class DuelMatchView {

    private DuelMatchView() {}

    public record Look(String image, String facing, Object skill) {
        public static final Look EMPTY = new Look(null, null, null);
    }

    public record Face(String name, List<Look> looks) {}

    public record DeckCard(String card, String name, String icon, boolean passive, int opensAtTurn) {}

    public record SideEffect(String id, String name, String text, String more, int cut, String needs) {}

    public record Side(String name, List<Look> looks, int startLife, int startMemory, int memoryCap, String startType, List<DeckCard> deck,
                       String plan, int grown, int[] evoHearts, Skills[] skills, String[] types, int[] lostPoints, boolean noZero,
                       List<SideEffect> effects) {}

    public record TurnSide(int stage, boolean fused, String type, int startLoss, int life, int memory, int memoryIn, int stickerPaid,
                           boolean chose, String formWhy, String armWhy, List<DuelSlot> slots, List<DuelSlot> slotsAfter, int evoPaid,
                           boolean evoShort, boolean revertedAfter, int startHeal, int memoryFx, String effectLit, boolean[] effectSeen,
                           @JsonInclude(JsonInclude.Include.NON_NULL) String skill,
                           @JsonInclude(JsonInclude.Include.NON_NULL) String skillFrom,
                           @JsonInclude(JsonInclude.Include.NON_NULL) Long power,
                           @JsonInclude(JsonInclude.Include.NON_NULL) Boolean zeroed,
                           @JsonInclude(JsonInclude.Include.NON_NULL) Boolean halved,
                           @JsonInclude(JsonInclude.Include.NON_NULL) Boolean unblocked) {}

    public record Step(int side, String card, @JsonInclude(JsonInclude.Include.NON_NULL) Boolean reply) {}

    public record Turn(int turn, int lossMultiplier, Integer winner, int lost, List<TurnSide> sides, List<DuelEvent> events,
                       @JsonInclude(JsonInclude.Include.NON_NULL) Integer lead,
                       @JsonInclude(JsonInclude.Include.NON_NULL) List<Step> steps) {}

    public record Result(int winner, int turns, int[] life, boolean tieBreak, int[] evoPaid, int[] memSpent) {}

    public record Match(String id, List<Side> sides, List<Turn> turns, Result result) {}
}
