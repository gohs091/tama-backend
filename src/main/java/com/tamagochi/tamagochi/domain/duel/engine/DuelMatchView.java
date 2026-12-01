package com.tamagochi.tamagochi.domain.duel.engine;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * 화면이 받는 한 판의 모양 (프론트 src/duel/types.ts 의 DuelMatch 와 같은 JSON). 프론트 judgeDuel 과 같은 값을 만든다.
 * 주의: sides 에는 두 쪽의 가방(deck)이 다 들어 있다. 폰에 보낼 때 상대 가방을 가리는 일은 부르는 쪽(광장 1대1 · 대회)이 한다.
 */
public final class DuelMatchView {

    private DuelMatchView() {}

    /** 한 단계의 모습 (그림이 없으면 null). skill 은 화면의 기술 연출 (서버는 모양을 모르고 그대로 싣는다) */
    public record Look(String image, String facing, Object skill) {
        public static final Look EMPTY = new Look(null, null, null);
    }

    /** 화면에 보이는 것만 담은 한쪽의 겉모습 (이름 · 낙서 · 스케치 · 완성작 그림) */
    public record Face(String name, List<Look> looks) {}

    public record DeckCard(String card, String name, String icon, boolean passive, int opensAtTurn) {}

    /** 한 모습의 고유 효과 (화면에 보이는 것) */
    public record SideEffect(String id, String name, String text, String more, int cut, String needs) {}

    public record Side(String name, List<Look> looks, int startLife, int startMemory, int memoryCap, String startType, List<DeckCard> deck,
                       String plan, int grown, int[] evoHearts, Skills[] skills, String[] types, int[] lostPoints, boolean noZero,
                       List<SideEffect> effects) {}

    /** 한 턴에서 한쪽. skill … unblocked 는 맞붙은 턴에만 싣는다 */
    public record TurnSide(int stage, boolean fused, String type, int startLoss, int life, int memory, int memoryIn, int stickerPaid,
                           boolean chose, String formWhy, String armWhy, List<DuelSlot> slots, List<DuelSlot> slotsAfter, int evoPaid,
                           boolean evoShort, boolean revertedAfter, int startHeal, int memoryFx, String effectLit, boolean[] effectSeen,
                           @JsonInclude(JsonInclude.Include.NON_NULL) String skill,
                           @JsonInclude(JsonInclude.Include.NON_NULL) String skillFrom,
                           @JsonInclude(JsonInclude.Include.NON_NULL) Long power,
                           @JsonInclude(JsonInclude.Include.NON_NULL) Boolean zeroed,
                           @JsonInclude(JsonInclude.Include.NON_NULL) Boolean halved,
                           @JsonInclude(JsonInclude.Include.NON_NULL) Boolean unblocked) {}

    /** 번갈아 켜기의 한 걸음 (켠 순서대로). card 가 null 이면 넘김 · reply 상대가 먼저 켠 것에 맞서 켜져 뜻을 냈다 (그때만 true) */
    public record Step(int side, String card, @JsonInclude(JsonInclude.Include.NON_NULL) Boolean reply) {}

    /** winner 이 턴에 이긴 쪽 (null 이면 맞붙기 전에 끝났다) · lead 턴 플레이어 · steps 딱지를 켠 순서 (넘김 포함. 맞붙기 전에 끝난 턴은 둘 다 없다) */
    public record Turn(int turn, int lossMultiplier, Integer winner, int lost, List<TurnSide> sides, List<DuelEvent> events,
                       @JsonInclude(JsonInclude.Include.NON_NULL) Integer lead,
                       @JsonInclude(JsonInclude.Include.NON_NULL) List<Step> steps) {}

    public record Result(int winner, int turns, int[] life, boolean tieBreak, int[] evoPaid, int[] memSpent) {}

    public record Match(String id, List<Side> sides, List<Turn> turns, Result result) {}
}
