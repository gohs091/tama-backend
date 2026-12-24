package com.tamagochi.tamagochi.domain.duel.engine;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public final class SideState {
    int life = DuelRules.START_LIFE;
    int mem = DuelRules.MEM_START;
    final Map<String, Integer> cd;
    final Map<String, Integer> used;
    final Set<String> paid;
    final Set<String> seen;
    int poison, rust, curse, ice, tick, stage, reached;
    boolean shortOn;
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
