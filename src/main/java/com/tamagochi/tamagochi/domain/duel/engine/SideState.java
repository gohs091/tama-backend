package com.tamagochi.tamagochi.domain.duel.engine;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 한쪽의 상태 (프론트 duelCore.ts 의 SideState). 판정이 턴마다 바꾸고, 두뇌는 복사본에 한 턴을 돌려 어림한다.
 * tick 이번 턴이 시작할 때 독으로 잃었다 · paid 값을 이미 낸 늘 붙는 스티커 · seen 이 듀얼에서 드러난 스티커 (상대 두뇌가 안다)
 * ice 얼음 상태가 남은 턴 · reached 지금까지 가 본 가장 높은 모습 · shortOn 지난 턴에 지름길이 붙어 있었다
 * chaos 다음 턴 기술이 무작위 · burned 태워서 버린 스티커 · fxUsed 한 판에 한 번인 효과를 이미 쓴 모습 · fxSeen 효과가 드러난 모습
 */
public final class SideState {
    int life = DuelRules.START_LIFE;
    int mem = DuelRules.MEM_START;
    final Map<String, Integer> cd;
    final Map<String, Integer> used;
    final Set<String> paid;
    final Set<String> seen;
    int poison, rust, curse, ice, tick, stage, reached;
    boolean shortOn;
    /** 이 판의 규칙 손잡이 (드래프트만) */
    DuelTune tune = DuelTune.NONE;
    int chaos;
    final Set<String> burned;
    final boolean[] fxUsed;
    final boolean[] fxSeen;

    SideState() {
        cd = new HashMap<>();
        used = new HashMap<>();
        paid = new HashSet<>();
        seen = new HashSet<>();
        burned = new HashSet<>();
        fxUsed = new boolean[3];
        fxSeen = new boolean[3];
    }

    private SideState(SideState x) {
        life = x.life;
        mem = x.mem;
        cd = new HashMap<>(x.cd);
        used = new HashMap<>(x.used);
        paid = new HashSet<>(x.paid);
        seen = new HashSet<>(x.seen);
        poison = x.poison;
        rust = x.rust;
        curse = x.curse;
        ice = x.ice;
        tick = x.tick;
        stage = x.stage;
        reached = x.reached;
        shortOn = x.shortOn;
        tune = x.tune;
        chaos = x.chaos;
        burned = new HashSet<>(x.burned);
        fxUsed = x.fxUsed.clone();
        fxSeen = x.fxSeen.clone();
    }

    SideState copy() {
        return new SideState(this);
    }

    int cdOf(String id) {
        return cd.getOrDefault(id, 0);
    }

    int usedOf(String id) {
        return used.getOrDefault(id, 0);
    }

    public int life() {
        return life;
    }

    public int mem() {
        return mem;
    }

    public int stage() {
        return stage;
    }

    static SideState[] copy(SideState[] s) {
        return new SideState[]{s[0].copy(), s[1].copy()};
    }
}
