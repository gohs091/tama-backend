package com.tamagochi.tamagochi.domain.economy;

import com.tamagochi.tamagochi.config.EconomyConfig;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 잉크 벌이의 숫자: 기본값 = 지금 동작, 잘못된 값이면 서버가 뜨지 않는다, 사냥 · 스파링의 계산 */
class EconomyRulesTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(EconomyConfig.class);

    @Test
    void 설정이_없으면_지금_동작이다() {
        runner.run(ctx -> assertThat(ctx.getBean(EconomyRules.class)).isEqualTo(EconomyRules.legacy()));
    }

    @Test
    void 잘못된_값이면_서버가_뜨지_않는다() {
        for (String bad : new String[]{
                "economy.hunt.ink-per-kill=-1", "economy.hunt.ink-per-kill=101", "economy.hunt.drain-every=0",
                "economy.hunt.light-kills-per-day=-5", "economy.hunt.painter-double-kills-per-day=-2",
                "economy.spar.light-cost=11", "economy.spar.light-cost=-1", "economy.spar.light-rounds-per-day=-1",
                "economy.hunt.ink-per-kill=two"}) {
            runner.withPropertyValues(bad).run(ctx -> assertThat(ctx).as(bad).hasFailed());
        }
    }

    @Test
    void 권하는_숫자는_뜬다() {
        runner.withPropertyValues("economy.hunt.ink-per-kill=2", "economy.hunt.drain-every=2", "economy.hunt.light-kills-per-day=1000",
                        "economy.hunt.painter-double-kills-per-day=100", "economy.spar.light-cost=2", "economy.spar.light-rounds-per-day=30",
                        "economy.attendance.enabled=true", "economy.quest.enabled=true")
                .run(ctx -> assertThat(ctx.getBean(EconomyRules.class)).isEqualTo(new EconomyRules(2, 2, 1000, 100, 2, 30, true, true)));
    }

    @Test
    void 지금_동작에서는_모든_마리가_예전_규칙이다() {
        EconomyRules legacy = EconomyRules.legacy();
        for (int n : new int[]{1, 2, 3, 100, 1000, 5000}) {
            assertThat(legacy.lightHunt(n)).isFalse();
            assertThat(legacy.huntCost(n, 1)).isEqualTo(1);
            assertThat(legacy.huntInk(n, false)).isEqualTo(1);
            assertThat(legacy.huntInk(n, true)).isEqualTo(2);
            assertThat(legacy.sparCost(n)).isEqualTo(10);
        }
    }

    @Test
    void 권하는_숫자의_계산() {
        EconomyRules r = new EconomyRules(2, 2, 1000, 100, 2, 30, false, false);
        assertThat(r.huntCost(1, 1)).isZero();
        assertThat(r.huntCost(2, 1)).isEqualTo(1);
        assertThat(r.huntCost(1001, 1)).isEqualTo(1);
        assertThat(r.huntCost(1002, 1)).isEqualTo(1);
        assertThat(r.huntInk(1, false)).isEqualTo(2);
        assertThat(r.huntInk(100, true)).isEqualTo(4);
        assertThat(r.huntInk(101, true)).isEqualTo(2);
        assertThat(r.huntInk(1000, false)).isEqualTo(2);
        assertThat(r.huntInk(1001, false)).isEqualTo(1);
        assertThat(r.huntInk(1001, true)).isEqualTo(2);
        assertThat(r.sparCost(30)).isEqualTo(2);
        assertThat(r.sparCost(31)).isEqualTo(10);
        // n = 0: 세지 않았다(가벼운 쪽이 꺼져 있어 커밋 뒤에 센다) → 예전 규칙
        assertThat(r.lightHunt(0)).isFalse();
        assertThat(r.huntInk(0, false)).isEqualTo(1);
        assertThat(r.sparCost(0)).isEqualTo(10);
        EconomyRules sparOnlyCost = new EconomyRules(1, 1, 0, -1, 2, 0, false, false);   // 판 수 없이 값만 바꾼 설정
        assertThat(sparOnlyCost.sparLightOn()).isFalse();
        assertThat(sparOnlyCost.sparCost(0)).isEqualTo(10);
        assertThat(r.huntLightOn()).isTrue();
        assertThat(EconomyRules.legacy().huntLightOn()).isFalse();
        assertThatThrownBy(() -> new EconomyRules(2, 0, 1000, 100, 2, 30, false, false)).isInstanceOf(IllegalArgumentException.class);
    }
}
