package com.tamagochi.tamagochi.service.battle;

public final class MeetBattleRules {
    private MeetBattleRules() {}

    public static final long CODE_VALID_MS = 10 * 60_000;
    public static final long WAITING_ROOM_TTL_MS = 10 * 60_000;
    public static final long INTRO_MS = 2_800;
    public static final long PROFILE_WAIT_MS = 3_000;
    public static final long COUNTDOWN_MS = 3_000;
    public static final long FIGHT_MS = 5_000;
    public static final long TICK_MS = 100;

    public static final int MAX_TAPS_PER_SECOND = 15;
    public static final int TAP_BURST = 3;
    public static final int KO_LEAD = 30;

    public static final int FREE_DAILY_BATTLES = 3;
    public static final int BATTLE_COST = 10;

    public static final int WIN_INK = 30;
    public static final int LOSE_INK = 10;
    public static final int DRAW_INK = 10;
    public static final int DAILY_REWARDED = 5;
    public static final int PAIR_DAILY_REWARDED = 2;

    public static final int TAUNT_COUNT = 8;
    public static final long TAUNT_GAP_MS = 600;
    public static final int THUMB_MAX_CHARS = 80_000;
}
