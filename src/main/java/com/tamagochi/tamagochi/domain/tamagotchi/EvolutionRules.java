package com.tamagochi.tamagochi.domain.tamagotchi;

/**
 * 진화 규칙. 게이지와 단계는 서버가 판정한다(클라이언트 값은 신뢰하지 않는다).
 * 프론트 src/utils/evolutionCondition.ts, evolutionGauge.ts 는 이 값을 서버 응답으로 받아 쓴다.
 */
public final class EvolutionRules {

    public static final int MIN_SATIATION = 50;  // 포만감 50 이상
    public static final int MIN_STRENGTH = 50;   // 파워 50 이상
    public static final int MAX_POOP = 0;        // 응가 0개

    private EvolutionRules() {
    }

    /** 다음 단계로 진화하는 데 필요한 게이지 칸 수. 완성작으로 가는 길이 가장 길다. 진화할 수 없는 단계는 0. */
    public static int gaugeMax(EvolutionStage stage) {
        return switch (stage) {
            case BABY -> 10;
            case CHILD -> 60;
            case EGG, ADULT -> 0;
        };
    }

    /** 5초 트레이닝의 탭 수 → 별 (15번 미만 1, 15~32번 2, 33번 이상 3). 꾹 누르기(초당 5번)는 별 2개까지 */
    public static int gainForTaps(int taps) {
        if (taps >= 33) return 3;
        if (taps >= 15) return 2;
        return 1;
    }

    // 진화에 드는 검은 잉크 (2026-12-12 주인: 진화 그림 값을 광고 수익이 내게). tamagotchi.evolve-ink.child · adult 가 서버가 켜질 때 넣는다 (EvolveInkConfig).
    // 진화 판정(서비스)과 상태 응답(정적 DTO)이 같은 값을 쓰도록 정적으로 둔다 (Tamagotchi.freeHatchAfter 와 같은 방식)
    private static volatile int childInk = 1500;
    private static volatile int adultInk = 2000;

    public static void setEvolveInk(int child, int adult) {
        if (child < 0 || adult < 0) throw new IllegalArgumentException("진화 잉크 값이 올바르지 않습니다.");
        childInk = child;
        adultInk = adult;
    }

    /** next 단계로 진화하는 데 드는 검은 잉크. 스케치 · 완성작이 아니면(깨어나기 등) 0 */
    public static int evolveInk(EvolutionStage next) {
        if (next == null) return 0;
        return switch (next) {
            case CHILD -> childInk;
            case ADULT -> adultInk;
            case EGG, BABY -> 0;
        };
    }

    public static EvolutionStage next(EvolutionStage stage) {
        return switch (stage) {
            case EGG -> EvolutionStage.BABY;
            case BABY -> EvolutionStage.CHILD;
            case CHILD -> EvolutionStage.ADULT;
            case ADULT -> null;
        };
    }
}
