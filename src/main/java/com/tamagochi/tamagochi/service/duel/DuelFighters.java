package com.tamagochi.tamagochi.service.duel;

import com.tamagochi.tamagochi.domain.duel.engine.DuelEffects;
import com.tamagochi.tamagochi.domain.duel.engine.DuelFx;
import com.tamagochi.tamagochi.domain.duel.engine.DuelInkTable;
import com.tamagochi.tamagochi.domain.duel.engine.DuelRules;
import com.tamagochi.tamagochi.domain.duel.engine.DuelistStats;
import com.tamagochi.tamagochi.domain.duel.engine.DuelistStats.GrowStats;
import com.tamagochi.tamagochi.domain.duel.engine.JudgePlayer;
import com.tamagochi.tamagochi.service.duel.DuelViews.Form;
import com.tamagochi.tamagochi.service.duel.DuelViews.GrowSum;
import com.tamagochi.tamagochi.service.duel.DuelViews.Ink;
import com.tamagochi.tamagochi.service.duel.DuelViews.Profile;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class DuelFighters {

    private DuelFighters() {}

    public static final Map<String, String> FAM_OF_INK = Map.ofEntries(
            Map.entry("plant", "plant"), Map.entry("flower", "plant"),
            Map.entry("steel", "steel"), Map.entry("engine", "steel"), Map.entry("clockwork", "steel"),
            Map.entry("ghost", "ghost"), Map.entry("ice", "ice"),
            Map.entry("fish", "fish"), Map.entry("marine", "fish"), Map.entry("crustacean", "fish"), Map.entry("tentacle", "fish"),
            Map.entry("beast", "beast"));

    public record Me(int grown, DuelistStats.Profile profile, DuelFx[] fx, JudgePlayer player) {
        public JudgePlayer with(List<String> deck, String plan) {
            JudgePlayer p = player;
            return new JudgePlayer(p.types(), p.sv(), p.ink(), p.lp(), p.noZero(), p.inkMatch(), p.body(), p.faction(), p.fam(),
                    List.copyOf(deck), p.grown(), plan, p.evoCost(), p.fx(), p.inkFam(), p.inkRegion());
        }
    }

    public static int[] fxRolls(double roll, double pick) {
        return new int[]{clamp(roll, 100), clamp(pick, 1000)};
    }

    private static int clamp(double v, int n) {
        return (int) Math.min(n - 1, Math.max(0, Math.floor(v * n)));
    }

    private static Ink inkOf(Form f) {
        return f != null && f.recorded() && f.ink() != null && f.ink().id() != null && !f.ink().id().isEmpty() ? f.ink() : null;
    }

    private static Form form(Profile p, int st) {
        Form found = null;
        for (Form f : p.forms()) if (f.duelStage() == st && found == null) found = f;
        return found;
    }

    private static GrowStats stats(int hunts, int trainings, int meats) {
        return new GrowStats(trainings, meats, hunts);
    }

    public static Me me(Profile p, DuelInkTable table) {
        if (p == null || !p.canDuel() || p.pet() == null || p.pet().grown() == null) return null;
        int grown = p.pet().grown();
        Ink ink1 = inkOf(form(p, 1)), ink2 = inkOf(form(p, 2));
        List<String> lineage = Arrays.asList(ink1 == null ? null : ink1.id(), ink2 == null ? null : ink2.id());
        GrowStats now = p.grow() == null ? null : stats(p.grow().hunts(), p.grow().trainings(), p.grow().meats());
        GrowStats[] at = new GrowStats[3];
        for (int st = 1; st <= 2; st++) {
            Form f = form(p, st);
            GrowSum g = f != null && f.recorded() ? f.growUntil() : null;
            at[st] = g != null ? stats(g.hunts(), g.trainings(), g.meats()) : (now != null ? now : GrowStats.ZERO);
        }
        List<GrowStats> growth = List.of(grown >= 1 ? at[1] : (now != null ? now : GrowStats.ZERO), at[1], at[2]);
        DuelistStats.Profile profile = new DuelistStats.Profile(lineage, growth, false);
        DuelFx[] fx = {null, fxAt(p, table, lineage, grown, 1), fxAt(p, table, lineage, grown, 2)};
        Ink latest = null;
        for (int st = 2; st >= 1 && latest == null; st--) if (st <= grown) latest = inkOf(form(p, st));
        String body = "NONE";
        for (int st = 2; st >= 1; st--) {
            Ink k = st <= grown ? inkOf(form(p, st)) : null;
            if (k != null && k.body() != null && !k.body().isEmpty()) {
                body = k.body();
                break;
            }
        }
        String fam = latest != null && latest.family() != null ? FAM_OF_INK.getOrDefault(latest.family(), "") : "";
        String faction = p.pet().faction() == null ? "" : p.pet().faction();
        DuelistStats.Stats s = DuelistStats.duelistStats(table, profile, fx);
        JudgePlayer player = new JudgePlayer(List.of(s.types()), List.of(s.sv()), s.ink(), null, s.noZero(), s.inkMatch(), body, faction, fam,
                List.of(), grown, null, null, Arrays.asList(s.fx()), Arrays.asList(s.inkFam()), Arrays.asList(s.inkRegion()));
        return new Me(grown, profile, fx, player);
    }

    private static DuelFx fxAt(Profile p, DuelInkTable table, List<String> lineage, int grown, int st) {
        Form f = form(p, st);
        if (f == null || !f.recorded() || st > grown || f.effectRoll() == null || f.effectPick() == null) return null;
        String ink = st == 2 ? (lineage.get(1) != null ? lineage.get(1) : lineage.get(0)) : lineage.get(0);
        if (ink == null) return null;
        int[] r = fxRolls(f.effectRoll(), f.effectPick());
        return DuelEffects.pickEffect(table.effectCands(ink), table.effectGrade(ink), r[0], r[1]);
    }

    public static List<String> readyDeck(List<String> pockets, String body) {
        if (pockets == null || pockets.size() != 5) return null;
        Set<String> seen = new HashSet<>();
        List<String> deck = new ArrayList<>();
        for (String c : pockets) {
            if (c == null || !DuelRules.bagCard(c) || !seen.add(c)) return null;
            String need = DuelRules.card(c).body();
            if (need != null && !need.equals(body)) return null;
            deck.add(c);
        }
        return deck;
    }
}
