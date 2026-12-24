package com.tamagochi.tamagochi.service.battle;

public final class MeetBattleServiceNameAccess {
    private MeetBattleServiceNameAccess() {
    }

    public static String battleName(String raw) {
        return MeetBattleService.battleName(raw);
    }
}
