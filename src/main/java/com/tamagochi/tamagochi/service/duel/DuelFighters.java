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

/**
 * 듀얼 프로필(pet_form 의 원재료 · pet_grow_day 의 합) → 판정 값. 프론트 PR #181 의 src/duel/live/duelLive.ts (readProfile · liveMe · fxRolls · FAM_OF_INK) 와 같은 식.
 * - 기술 숫자 · 잃는 하트 · 진화 값: 계보(스케치 · 완성작으로 진화할 때 쓰인 잉크)로. 기록이 없는 모습은 "잉크 없음" (주인 결정 2026-11-30).
 * - 타입의 키운 방향: 모습마다 "그 모습이 되기까지 키운 것"(growUntil). 낙서는 스케치가 되기까지 키운 것, 아직 낙서면 지금까지 키운 것. 기록이 없는 모습은 지금까지 키운 것.
 * - 고유 효과: 그 모습에 바른 잉크(완성작에 잉크가 없으면 스케치의 잉크)와 진화할 때 서버가 굴린 운 둘. 기록이 없는 모습은 효과 없음. 키운 모습까지만.
 * - 몸: 가장 최근에 바른 잉크가 바꾼 하체 (없으면 NONE). 계열(면역): 가장 최근 잉크의 계열을 FAM_OF_INK 로.
 * 상태가 없는 순수 함수만 있다.
 */
public final class DuelFighters {

    private DuelFighters() {}

    /** 잉크 표의 계열 → 판정의 계열(독 · 부식 · 저주 · 얼음이 안 듣는 계열). 표에 없는 계열은 '' */
    public static final Map<String, String> FAM_OF_INK = Map.ofEntries(
            Map.entry("plant", "plant"), Map.entry("flower", "plant"),
            Map.entry("steel", "steel"), Map.entry("engine", "steel"), Map.entry("clockwork", "steel"),
            Map.entry("ghost", "ghost"), Map.entry("ice", "ice"),
            Map.entry("fish", "fish"), Map.entry("marine", "fish"), Map.entry("crustacean", "fish"), Map.entry("tentacle", "fish"),
            Map.entry("beast", "beast"));

    /** 판정에 넘기는 내 끄적이 (가방 · 작전은 따로). player 의 deck · plan 은 비어 있다 */
    public record Me(int grown, DuelistStats.Profile profile, DuelFx[] fx, JudgePlayer player) {

        /** 가방 · 작전을 넣은 판정 값 */
        public JudgePlayer with(List<String> deck, String plan) {
            JudgePlayer p = player;
            return new JudgePlayer(p.types(), p.sv(), p.ink(), p.lp(), p.noZero(), p.inkMatch(), p.body(), p.faction(), p.fam(),
                    List.copyOf(deck), p.grown(), plan, p.evoCost(), p.fx(), p.inkFam(), p.inkRegion());
        }
    }

    /** 효과 운: 서버가 굴린 0 이상 1 미만의 수 둘 → r100(0 ~ 99) · r1000(0 ~ 999) */
    public static int[] fxRolls(double roll, double pick) {
        return new int[]{clamp(roll, 100), clamp(pick, 1000)};
    }

    private static int clamp(double v, int n) {
        return (int) Math.min(n - 1, Math.max(0, Math.floor(v * n)));
    }

    /** 기록이 있는 모습의 잉크만 (기록이 없는 모습은 잉크가 와도 쓰지 않는다) */
    private static Ink inkOf(Form f) {
        return f != null && f.recorded() && f.ink() != null && f.ink().id() != null && !f.ink().id().isEmpty() ? f.ink() : null;
    }

    private static Form form(Profile p, int st) {
        Form found = null;
        for (Form f : p.forms()) if (f.duelStage() == st && found == null) found = f;
        return found;
    }

    /** 키운 방향(서버의 횟수) → 판정의 세 스탯: 트레이닝 → 위력 · 고기 → 무게 · 광장 사냥 → 날쌤 */
    private static GrowStats stats(int hunts, int trainings, int meats) {
        return new GrowStats(trainings, meats, hunts);
    }

    /** 듀얼 프로필 → 판정 값 (듀얼을 못 하면 null: 알 · 끄적이 없음) */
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

    /**
     * 듀얼에 들고 갈 가방 (프론트 bagRules.ts 의 readyDeck): 주머니 다섯이 다 찼고, 모두 판정이 아는 가방 스티커이고, 몸에 맞고, 같은 스티커가 두 번 없을 때만.
     * 가진 스티커인지는 가방을 저장할 때 DuelBagService 가 본다. 안 되면 null
     */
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
