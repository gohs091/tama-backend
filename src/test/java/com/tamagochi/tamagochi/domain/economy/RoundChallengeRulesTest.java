package com.tamagochi.tamagochi.domain.economy;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RoundChallengeRulesTest {

    private final RoundChallengeRules rules = RoundChallengeRules.load();

    @Test
    void 기본_숫자는_파일에_있다() {
        assertThat(rules).isEqualTo(new RoundChallengeRules(25, 5, 4, 1, 100, 1000, 200, 5, 4, 21600));
    }

    @Test
    void 깬_라운드마다_4_더하기_i_이고_다_깨면_덤이_붙는다() {
        assertThat(rules.ink(0, false)).isZero();
        assertThat(rules.ink(1, false)).isEqualTo(5);
        assertThat(rules.ink(24, false)).isEqualTo(396);
        assertThat(rules.ink(25, false)).isEqualTo(525);
    }

    @Test
    void 라운드_잉크만_셀_때는_덤이_없다() {
        assertThat(rules.roundInk(0)).isZero();
        assertThat(rules.roundInk(24)).isEqualTo(396);
        assertThat(rules.roundInk(25)).isEqualTo(425);
    }

    @Test
    void 하트를_잃었어도_살아남아_끝냈으면_덤이_붙는다() {
        assertThat(rules.ink(21, true)).isEqualTo(rules.roundInk(21) + 100);
        assertThat(rules.ink(24, true)).isEqualTo(496);
        assertThat(rules.ink(25, true)).isEqualTo(525);
        assertThat(rules.ink(20, true)).isEqualTo(rules.roundInk(20));
        assertThat(rules.ink(24, false)).isEqualTo(396);
    }

    @Test
    void 광고_보상은_번_만큼이고_적어도_200이다() {
        assertThat(rules.adBonus(5)).isEqualTo(200);
        assertThat(rules.adBonus(200)).isEqualTo(200);
        assertThat(rules.adBonus(525)).isEqualTo(525);
    }

    @Test
    void 하루_상한을_넘지_않게_자른다() {
        assertThat(rules.grant(525, 0)).isEqualTo(525);
        assertThat(rules.grant(525, 525)).isEqualTo(475);
        assertThat(rules.grant(525, 1000)).isZero();
        assertThat(rules.grant(525, 1200)).isZero();
    }

    @Test
    void 이상한_설정은_거절한다() {
        assertThatThrownBy(() -> RoundChallengeRules.parse(new ObjectMapper().readTree(
                "{\"rounds\":25,\"hearts\":5,\"inkBase\":4,\"inkPerRound\":1,\"clearBonus\":100,\"dailyCap\":1000,\"adBonusMin\":200,\"adDailyLimit\":5,\"minSecondsPerRound\":4,\"maxRunSeconds\":100}")))
                .hasMessageContaining("maxRunSeconds");
        assertThatThrownBy(() -> RoundChallengeRules.parse(new ObjectMapper().readTree("{\"rounds\":25,\"hearts\":5}")))
                .hasMessageContaining("inkBase");
    }
}
