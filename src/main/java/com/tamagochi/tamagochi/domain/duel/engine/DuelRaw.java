package com.tamagochi.tamagochi.domain.duel.engine;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

public final class DuelRaw {

    private DuelRaw() {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Turn(int t, int mul, List<String> note, int[] life, int[] mem, String[] ty, String[] sk, int[] st, boolean[] fus,
                       int w, int lost, String[] form, int[] evo, String[] fx, Integer lead, List<DuelCore.Arm> seq, List<List<String>> arm,
                       String[] why, int[] burst, int[] spend, int[] memIn, int[] reply, int[] next, List<String> rest) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Detail(int[] startLoss, int[] startHeal, String[] fxLit, boolean[][] fxSeen, List<DuelEvent> events,
                         List<List<DuelSlot>> slots, List<List<DuelSlot>> slotsAfter, boolean clash, int[] stage, int[] memIn,
                         int[] evoPaid, boolean[] evoShort, boolean[] reverted, boolean[] lit,
                         String[] skill, String[] skillFrom, long[] power, boolean[] zeroed, boolean[] halved, boolean[] unblocked,
                         List<List<String>> answered) {}

    public record Duel(int win, int turns, int[] life, int[] mem, List<Turn> log, List<Integer> wseq, int[] paid, int[] evos, int[] spent,
                       List<List<Integer>> fxSeen, List<Detail> detail) {}
}
