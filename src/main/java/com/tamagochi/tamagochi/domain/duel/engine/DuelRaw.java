package com.tamagochi.tamagochi.domain.duel.engine;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * 계산판과 같은 모양의 판 기록 (프론트 devJudge.ts 의 RawDuel · RawTurn · RawDetail). 기대값 파일이 이 모양(detail 빼고)을 비교한다.
 * 화면이 받는 모양은 {@link DuelMatchView} 다.
 */
public final class DuelRaw {

    private DuelRaw() {}

    /**
     * 한 턴. ty · sk · fus · fx · lead · seq · arm · why · burst · spend · memIn · reply · next · rest 는 독으로 먼저 끝난 턴에는 없다(null).
     * lead 턴 플레이어 · seq 켠 순서(넘김 포함: [쪽, null]) · arm 쪽마다 켠 것(켠 순서) · reply 받아친 수 · next 상대가 켠 바로 뒤에 켠 수
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Turn(int t, int mul, List<String> note, int[] life, int[] mem, String[] ty, String[] sk, int[] st, boolean[] fus,
                       int w, int lost, String[] form, int[] evo, String[] fx, Integer lead, List<DuelCore.Arm> seq, List<List<String>> arm,
                       String[] why, int[] burst, int[] spend, int[] memIn, int[] reply, int[] next, List<String> rest) {}

    /** 화면에 필요해서 더 붙인 것. skill … unblocked 는 맞붙은 턴에만. answered 받아쳐서 켜진 딱지 [쪽] (맞붙기 전에 끝난 턴은 없음) */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Detail(int[] startLoss, int[] startHeal, String[] fxLit, boolean[][] fxSeen, List<DuelEvent> events,
                         List<List<DuelSlot>> slots, List<List<DuelSlot>> slotsAfter, boolean clash, int[] stage, int[] memIn,
                         int[] evoPaid, boolean[] evoShort, boolean[] reverted, boolean[] lit,
                         String[] skill, String[] skillFrom, long[] power, boolean[] zeroed, boolean[] halved, boolean[] unblocked,
                         List<List<String>> answered) {}

    /**
     * 한 판. win 이긴 쪽 · turns 턴 수 · life 남은 하트 · mem 남은 연필심 · wseq 턴마다 이긴 쪽 · paid 진화에 낸 연필심
     * evos 진화한 단계 수 · spent 쓴 연필심 합 · fxSeen 효과가 드러난 모습 · detail 턴마다 화면용 기록
     */
    public record Duel(int win, int turns, int[] life, int[] mem, List<Turn> log, List<Integer> wseq, int[] paid, int[] evos, int[] spent,
                       List<List<Integer>> fxSeen, List<Detail> detail) {}
}
