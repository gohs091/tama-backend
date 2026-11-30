package com.tamagochi.tamagochi.domain.sticker;

import com.tamagochi.tamagochi.domain.sticker.StickerCatalog.Pack;
import com.tamagochi.tamagochi.domain.sticker.StickerCatalog.Sticker;
import com.tamagochi.tamagochi.domain.sticker.StickerPackRoller.Roll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** 봉지 뜯기 (순수 함수): 표의 확률대로 나오는지, 한 봉지 안에서 안 겹치는지, 천장 */
class StickerPackRollerTest {

    private final StickerCatalog catalog = StickerCatalog.load();
    private final Pack forest = catalog.pack("forest").orElseThrow();
    private static final int N = 100_000;

    @Test
    @DisplayName("10만 봉지(천장 없이): 첫 장의 등급 비율이 표와 맞고, 한 장씩 비율이 '남은 것 가운데 같은 비율' 계산과 맞고, 한 봉지 안에서 안 겹친다")
    void ratiosMatchTable() {
        SplittableRandom r = new SplittableRandom(20261130L);
        Map<StickerTier, Integer> firstTier = new EnumMap<>(StickerTier.class);
        Map<String, Integer> seen = new HashMap<>();
        for (int i = 0; i < N; i++) {
            Roll roll = StickerPackRoller.roll(forest, 0, r);   // 세기 0: 천장이 끼지 않는다
            assertThat(roll.cards()).hasSize(2);
            assertThat(roll.cards().get(0)).isNotEqualTo(roll.cards().get(1));
            assertThat(roll.pity()).isFalse();
            firstTier.merge(roll.cards().get(0).tier(), 1, Integer::sum);
            for (Sticker s : roll.cards()) seen.merge(s.id(), 1, Integer::sum);
        }
        // 첫 장: 등급 확률 그대로 (4 시그마 안)
        for (StickerTier t : StickerTier.values()) {
            double p = StickerCatalog.tierChance(forest, t).doubleValue();
            double got = firstTier.getOrDefault(t, 0) / (double) N;
            assertThat(got).as(t.name()).isCloseTo(p, within(4 * Math.sqrt(p * (1 - p) / N)));
        }
        // 두 장 모두: P(둘째 = s) = Σ_{f ≠ s} c_f · c_s / (1 − c_f)
        for (Sticker s : forest.contents()) {
            double cs = StickerCatalog.chance(forest, s).doubleValue();
            double second = 0;
            for (Sticker f : forest.contents()) {
                if (f.equals(s)) continue;
                double cf = StickerCatalog.chance(forest, f).doubleValue();
                second += cf * cs / (1 - cf);
            }
            double expect = (cs + second) / 2;   // 한 장마다 평균
            double got = seen.getOrDefault(s.id(), 0) / (2.0 * N);
            assertThat(got).as(s.id()).isCloseTo(expect, within(4 * Math.sqrt(expect * (1 - expect) / (2.0 * N))));
        }
    }

    @Test
    @DisplayName("천장: 열 봉지 동안 무지개가 없으면 열한 번째 봉지의 둘째 장은 무지개 (첫 장이 무지개면 둘째 장은 보통). 무지개가 나오면 세기 0")
    void pity() {
        SplittableRandom r = new SplittableRandom(7L);
        int forced = 0;
        Map<String, Integer> forcedIds = new HashMap<>();
        for (int i = 0; i < 20_000; i++) {
            Roll roll = StickerPackRoller.roll(forest, 10, r);
            boolean firstTop = roll.cards().get(0).tier() == StickerTier.RAINBOW;
            assertThat(roll.top()).isTrue();   // 어느 쪽이든 무지개는 하나 이상
            if (firstTop) {
                assertThat(roll.pity()).isFalse();
            } else {
                assertThat(roll.pity()).isTrue();
                assertThat(roll.cards().get(1).tier()).isEqualTo(StickerTier.RAINBOW);
                forced++;
                forcedIds.merge(roll.cards().get(1).id(), 1, Integer::sum);
            }
            assertThat(StickerPackRoller.nextSinceTop(forest, 10, roll)).isZero();
        }
        // 천장으로 나온 무지개는 넷이 25%씩
        for (Sticker s : forest.contents().stream().filter(s -> s.tier() == StickerTier.RAINBOW).toList()) {
            assertThat(forcedIds.getOrDefault(s.id(), 0) / (double) forced).as(s.id()).isCloseTo(0.25, within(0.02));
        }
        // 세기 9 까지는 천장이 끼지 않는다
        SplittableRandom r2 = new SplittableRandom(8L);
        for (int i = 0; i < 2_000; i++) assertThat(StickerPackRoller.roll(forest, 9, r2).pity()).isFalse();
    }

    @Test
    @DisplayName("이어서 10만 봉지: 무지개 없이 열한 봉지가 이어지는 일이 없다 (천장), 세기는 무지개가 나오면 0 · 아니면 +1")
    void pitySequence() {
        SplittableRandom r = new SplittableRandom(99L);
        int since = 0, longest = 0, pities = 0;
        for (int i = 0; i < N; i++) {
            Roll roll = StickerPackRoller.roll(forest, since, r);
            if (roll.pity()) pities++;
            int next = StickerPackRoller.nextSinceTop(forest, since, roll);
            assertThat(next).isEqualTo(roll.top() ? 0 : since + 1);
            since = next;
            longest = Math.max(longest, since);
        }
        assertThat(longest).isLessThanOrEqualTo(10);
        assertThat(pities).isPositive();
    }

    @Test
    @DisplayName("뽑기는 값(잉크 · 붉은 잉크 · 쿠폰)을 받지 않는다: 같은 난수면 같은 결과, 5봉지는 1봉지 다섯 번과 같다")
    void sameSeedSameResult() {
        SplittableRandom a = new SplittableRandom(5L), b = new SplittableRandom(5L);
        int since = 0;
        for (int i = 0; i < 5; i++) {
            Roll x = StickerPackRoller.roll(forest, since, a);
            Roll y = StickerPackRoller.roll(forest, since, b);
            assertThat(x).isEqualTo(y);
            since = StickerPackRoller.nextSinceTop(forest, since, x);
        }
        assertThat(List.of(StickerPackRoller.class.getDeclaredMethods()))
                .noneMatch(m -> List.of(m.getParameterTypes()).contains(PackPay.class));
    }

    @Test
    @DisplayName("광장 덤의 한 장(pickOne)은 봉지 첫 장과 같은 비율")
    void pickOneRatio() {
        SplittableRandom r = new SplittableRandom(3L);
        Map<StickerTier, Integer> tiers = new EnumMap<>(StickerTier.class);
        for (int i = 0; i < N; i++) tiers.merge(StickerPackRoller.pickOne(forest, r.nextDouble()).tier(), 1, Integer::sum);
        for (StickerTier t : StickerTier.values()) {
            double p = StickerCatalog.tierChance(forest, t).doubleValue();
            assertThat(tiers.getOrDefault(t, 0) / (double) N).as(t.name()).isCloseTo(p, within(4 * Math.sqrt(p * (1 - p) / N)));
        }
    }
}
