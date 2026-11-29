package com.tamagochi.tamagochi.domain.tamagotchi;

/**
 * 진화(부화 포함) 한 번의 원재료: {@link Tamagotchi#evolve} 가 무엇이든 바꾸기 전에 읽어 둔 값이다.
 * 진화는 대표 잉크 칸을 비우고 배틀 전적을 0으로 돌리므로, 그 전에 적어 두지 않으면 사라진다.
 * DB 에 두지 않고 끄적이 객체에만 잠깐 붙어 있다가 PetFormRecorder 가 pet_form 에 옮겨 적는다.
 *
 * @param from         진화 전 단계
 * @param to           진화 뒤 단계
 * @param petPublicId  끄적이 공개 ID
 * @param inkMain      대표 잉크 칸 (setInkLoadout 이 비우는 세 칸 그대로)
 * @param inkFamily1   계열 잉크 칸 1 (예전 앱이 여기에만 넣었으면 이것이 쓰인 잉크다)
 * @param inkFamily2   계열 잉크 칸 2
 * @param level        진화 직전 레벨 · 경험치 · 지금 단계를 시작한 레벨
 * @param zoneStart    지금 단계의 진화 가능 구간 (알·완성작은 0)
 * @param inZone       진화 가능 구간이었다
 * @param overdue      구간 끝을 넘겼다 (저절로 진화)
 * @param satiety      포만감 (100 - hunger)
 * @param legendGlow   진화 전 금테 여부
 * @param championTier 이번 단계 배틀 등급 (진화하며 위력 보너스를 받는다)
 */
public record EvolutionTrace(
        EvolutionStage from, EvolutionStage to, String petPublicId,
        String inkMain, String inkFamily1, String inkFamily2,
        int level, int exp, int stageStartLevel, int zoneStart, int zoneEnd, boolean inZone, boolean overdue,
        int might, int weightDg, int strength, int satiety, int poopCount, int feedCount, String faction,
        boolean legendGlow, int championTier, int sparWins, int sparLosses) {

    /** 부화 · 직접 진화 · 저절로 진화 · 그 밖(개발용 강제 진화처럼 구간 밖에서 올린 것) */
    public enum How { HATCH, MANUAL, AUTO, FORCED }

    public How how() {
        if (from == EvolutionStage.EGG) return How.HATCH;
        if (overdue) return How.AUTO;
        if (inZone) return How.MANUAL;
        return How.FORCED;
    }

    /** 이번 진화에 쓰인 잉크 하나: 대표 잉크, 없으면 첫 계열 칸 (금테 · 진화 그림과 같은 규칙) */
    public String inkUsed() {
        return inkMain != null ? inkMain : inkFamily1;
    }
}
