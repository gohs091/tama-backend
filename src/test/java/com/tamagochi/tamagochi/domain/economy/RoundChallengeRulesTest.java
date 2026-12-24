package com.tamagochi.tamagochi.domain.economy;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RoundChallengeRulesTest {

    private final RoundChallengeRules rules = RoundChallengeRules.load();

    @Test
    void 기본_숫자는_파일에_있다() {
        assertThat(rules).isEqualTo(new RoundChallengeRules(25, 4, 1, 100, 1000, 4, 21600));
    }

    @Test
    void 깬_라운드마다_4_더하기_i_이고_다_깨면_덤이_붙는다() {
        assertThat(rules.ink(0)).isZero();
        assertThat(rules.ink(1)).isEqualTo(5);
        assertThat(rules.ink(24)).isEqualTo(396);
        assertThat(rules.ink(25)).isEqualTo(525);
    }

    @Test
    void 라운드_잉크만_셀_때는_덤이_없다() {
        assertThat(rules.roundInk(0)).isZero();
        assertThat(rules.roundInk(24)).isEqualTo(396);
        assertThat(rules.roundInk(25)).isEqualTo(425);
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
                "{\"rounds\":25,\"inkBase\":4,\"inkPerRound\":1,\"clearBonus\":100,\"dailyCap\":1000,\"minSecondsPerRound\":4,\"maxRunSeconds\":100}")))
                .hasMessageContaining("maxRunSeconds");
        assertThatThrownBy(() -> RoundChallengeRules.parse(new ObjectMapper().readTree("{\"rounds\":25}")))
                .hasMessageContaining("inkBase");
    }
}
