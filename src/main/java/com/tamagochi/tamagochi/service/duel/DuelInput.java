package com.tamagochi.tamagochi.service.duel;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.tamagochi.tamagochi.domain.duel.engine.DuelMatchView;
import com.tamagochi.tamagochi.domain.duel.engine.JudgePlayer;
import com.tamagochi.tamagochi.service.storage.PetImageUrls;

import java.util.ArrayList;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record DuelInput(String petId, String name, Integer grown, JudgePlayer player, List<LookKey> looks) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record LookKey(String key, String facing) {}

    public DuelMatchView.Face face() {
        List<DuelMatchView.Look> out = new ArrayList<>();
        for (int k = 0; k < 3; k++) {
            LookKey l = looks != null && k < looks.size() ? looks.get(k) : null;
            out.add(l == null ? DuelMatchView.Look.EMPTY : new DuelMatchView.Look(PetImageUrls.of(l.key()), l.facing(), null));
        }
        return new DuelMatchView.Face(name == null ? "" : name, out);
    }
}
