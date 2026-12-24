package com.tamagochi.tamagochi.service.battle;

import com.fasterxml.jackson.databind.JsonNode;
import com.tamagochi.tamagochi.domain.battle.BattleSkill;

public final class BattleSkillServiceTestAccess {
    private BattleSkillServiceTestAccess() {
    }

    public static BattleSkill parse(JsonNode n) {
        return BattleSkillService.parse(n);
    }
}
