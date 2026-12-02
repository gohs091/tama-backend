package com.tamagochi.tamagochi.domain.draft;

import com.tamagochi.tamagochi.domain.duel.engine.DuelRules;
import com.tamagochi.tamagochi.domain.sticker.StickerCatalog;
import com.tamagochi.tamagochi.domain.sticker.StickerTier;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** 드래프트 규칙 표 · 세 장 (스프링 없이) */
class DraftRulesTest {

    static final DraftRules RULES = DraftRules.load(StickerCatalog.load());

    @Test
    void 표를_읽는다() {
        assertThat(RULES.picks()).isEqualTo(5);
        assertThat(RULES.maxWins()).isEqualTo(5);
        assertThat(RULES.maxLosses()).isEqualTo(2);
        assertThat(RULES.rewards()).hasSize(6);
        assertThat(RULES.reward(5).redInk()).isPositive();
        assertThat(RULES.reward(0).redInk()).isZero();
        for (int w = 1; w <= 5; w++) assertThat(RULES.reward(w).ink()).isGreaterThan(RULES.reward(w - 1).ink());
        assertThat(DraftRules.daySeed(LocalDate.of(2026, 12, 2))).isEqualTo(20261202);
    }

    @Test
    void 세_장은_같은_등급_몸에_맞고_안_고른_것_다시_물어도_같다() {
        Map<StickerTier, Integer> tiers = new EnumMap<>(StickerTier.class);
        int fifthLow = 0;
        for (String body : List.of("NONE", "QUAD", "FLY", "TANK", "HUMAN")) {
            for (int day = 0; day < 200; day++) {
                int seed = 20270000 + day;
                List<String> taken = new ArrayList<>();
                for (int n = 0; n < 5; n++) {
                    DraftRules.Offer o = RULES.offer(seed, n, body, taken);
                    assertThat(RULES.offer(seed, n, body, taken)).isEqualTo(o);
                    assertThat(o.cards()).hasSize(3).doesNotHaveDuplicates();
                    for (String c : o.cards()) {
                        assertThat(taken).doesNotContain(c);
                        assertThat(DuelRules.bagCard(c)).isTrue();
                        String need = DuelRules.card(c).body();
                        assertThat(need == null || need.equals(body)).as(c + " 몸 " + body).isTrue();
                    }
                    if (n < 4) tiers.merge(o.tier(), 1, Integer::sum);
                    else if (o.tier() != StickerTier.SHINY && o.tier() != StickerTier.RAINBOW) fifthLow++;
                    taken.add(o.cards().get(day % 3));
                }
            }
        }
        assertThat(fifthLow).isZero();
        int total = tiers.values().stream().mapToInt(Integer::intValue).sum();
        // 1 ~ 4번째: C 50 · U 32 · R 14 · SR 4% 근처
        assertThat(tiers.get(StickerTier.BASIC) * 100.0 / total).isBetween(44.0, 56.0);
        assertThat(tiers.get(StickerTier.STAR) * 100.0 / total).isBetween(26.0, 38.0);
        assertThat(tiers.get(StickerTier.SHINY) * 100.0 / total).isBetween(10.0, 18.0);
        assertThat(tiers.get(StickerTier.RAINBOW) * 100.0 / total).isBetween(2.0, 7.0);
    }
}
