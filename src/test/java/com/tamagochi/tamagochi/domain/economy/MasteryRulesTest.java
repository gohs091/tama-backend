package com.tamagochi.tamagochi.domain.economy;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MasteryRulesTest {

    private final MasteryRules rules = MasteryRules.load();

    @Test
    void 기본_숫자는_파일에_있다() {
        assertThat(rules).isEqualTo(new MasteryRules(List.of(400, 1000, 2000), List.of("heavy", "burn", "weaken", "drain", "bind", "multi")));
        assertThat(rules.max()).isEqualTo(3);
        assertThat(rules.cost(1)).isEqualTo(400);
        assertThat(rules.cost(3)).isEqualTo(2000);
    }

    @Test
    void 산_적_없는_기술은_0단계로_채운다() {
        assertThat(rules.levels(Map.of("burn", 2, "gone", 3)))
                .containsExactlyInAnyOrderEntriesOf(Map.of("heavy", 0, "burn", 2, "weaken", 0, "drain", 0, "bind", 0, "multi", 0));
    }

    @Test
    void 이상한_설정은_거절한다() {
        for (String bad : List.of("{\"costs\":[],\"skills\":[\"heavy\"]}", "{\"costs\":[0],\"skills\":[\"heavy\"]}",
                "{\"costs\":[1],\"skills\":[\"heavy\",\"heavy\"]}", "{\"costs\":[1],\"skills\":[\"a:b\"]}", "{\"costs\":[1]}")) {
            assertThatThrownBy(() -> MasteryRules.parse(new ObjectMapper().readTree(bad))).isInstanceOf(IllegalStateException.class);
        }
    }
}
