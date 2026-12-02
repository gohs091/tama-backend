package com.tamagochi.tamagochi.domain.duel.engine;

/**
 * 판 하나에만 켜는 규칙 손잡이 (오늘의 드래프트 판에만 쓴다. 대회 · 광장 1대1 은 {@link #NONE}).
 * 판 상태({@link SideState})에 실려 다녀서 두뇌의 어림 · 직접 두기의 미리 보기도 같은 값으로 센다.
 * <ul>
 * <li>slotLock 진화하면 칸이 닫힌다 (주인 12/2): 스케치는 4번 칸, 완성작은 4 · 5번 칸. 닫힌 칸의 계책은 켤 수 없고 늘 켜짐이면 효과도 멈춘다. 낙서로 돌아가면 다시 열린다
 * <li>maxArms 한 턴에 쓰는 계책 수 상한 (0 = 없음). 늘 켜짐으로 붙어 있는 것도 센다 (칸 순서로 먼저)
 * <li>freeEvo 진화에 연필심이 안 든다 (칸이 닫히는 것이 값). 지름길 · 오뚝이처럼 진화값을 깎는 것은 뜻이 없다
 * <li>rebuyPct 진 쪽이 낙서로 돌아간 뒤 이미 가 본 모습까지 다시 진화할 때 내는 값의 몫(%, 100 = 그대로) · loseMem 지난 턴에 진 쪽이 더 받는 연필심 · freeSteps 값 없이 다시 오르는 단계 수
 * </ul>
 */
public record DuelTune(int rebuyPct, int loseMem, int freeSteps, boolean slotLock, int maxArms, boolean freeEvo) {

    public static final DuelTune NONE = new DuelTune(100, 0, 0, false, 0, false);
    /** 오늘의 드래프트 판 (주인 규칙 12/2: 진화는 연필심 0 · 진화하면 칸 닫힘 · 한 턴 3장) */
    public static final DuelTune DRAFT = new DuelTune(100, 0, 0, true, 3, true);

    boolean none() {
        return rebuyPct == 100 && loseMem == 0 && freeSteps == 0 && !slotLock && maxArms == 0 && !freeEvo;
    }

    boolean rebuy() {
        return rebuyPct != 100 || freeSteps != 0;
    }

    /** 그 모습에서 닫힌 칸인가 (칸 번호 0부터) */
    public boolean locked(int slot, int stage) {
        return slotLock && ((slot == 3 && stage >= 1) || (slot == 4 && stage >= 2));
    }
}
