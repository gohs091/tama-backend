package com.tamagochi.tamagochi.service.battle;

import java.util.Optional;

import static com.tamagochi.tamagochi.service.battle.MeetBattleRules.*;

public final class TugMatch {
    public record Outcome(int winner, boolean ko) {}

    private final long startAt;
    private int hostTaps;
    private int guestTaps;

    public TugMatch(long startAt) {
        this.startAt = startAt;
    }

    private int allowed(long now) {
        long elapsed = Math.max(0, Math.min(now, startAt + FIGHT_MS) - startAt);
        return (int) (MAX_TAPS_PER_SECOND * elapsed / 1000) + TAP_BURST;
    }

    public void addTaps(boolean host, int n, long now) {
        if (n <= 0 || now < startAt || now > startAt + FIGHT_MS + TICK_MS) return;
        int cap = allowed(now);
        if (host) hostTaps = Math.min(cap, hostTaps + n);
        else guestTaps = Math.min(cap, guestTaps + n);
    }

    public int hostTaps() { return hostTaps; }
    public int guestTaps() { return guestTaps; }

    public Optional<Outcome> decided(long now) {
        int lead = hostTaps - guestTaps;
        if (Math.abs(lead) >= KO_LEAD) return Optional.of(new Outcome(Integer.signum(lead), true));
        if (now - startAt >= FIGHT_MS) return Optional.of(new Outcome(Integer.signum(lead), false));
        return Optional.empty();
    }
}
