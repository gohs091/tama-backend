package com.tamagochi.tamagochi.service.away;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.tamagochi.tamagochi.domain.invasion.InvasionRules;

import java.util.List;

public final class AwayViews {

    private AwayViews() {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Foe(String name, String image, String starter, int stage, String facing) {}

    public record CutCard(String id, String name) {}

    public record Cut(int[] stage, CutCard card) {}

    public record Meet(Foe foe, boolean won, String line, Cut cut) {}

    public record Stored(List<Meet> meets, String found) {}

    public record Day(String day, List<Meet> meets, InvasionRules.Card found, boolean seen) {}
}
