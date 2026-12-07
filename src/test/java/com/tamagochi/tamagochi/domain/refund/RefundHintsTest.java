package com.tamagochi.tamagochi.domain.refund;

import com.tamagochi.tamagochi.domain.refund.RefundHints.InkJudgement;
import com.tamagochi.tamagochi.domain.refund.RefundHints.InkUse;
import com.tamagochi.tamagochi.domain.refund.RefundHints.ProRata;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class RefundHintsTest {

    @Test
    @DisplayName("가진 붉은 잉크가 산 양 이상이면 UNUSED 이고 산 만큼 거둘 수 있다")
    void unused() {
        assertThat(RefundHints.judgeInk(10, 10)).isEqualTo(new InkJudgement(InkUse.UNUSED, 10));
        assertThat(RefundHints.judgeInk(10, 45)).isEqualTo(new InkJudgement(InkUse.UNUSED, 10));
    }

    @Test
    @DisplayName("하나도 안 남았으면 USED 이고 거둘 것이 없다")
    void used() {
        assertThat(RefundHints.judgeInk(33, 0)).isEqualTo(new InkJudgement(InkUse.USED, 0));
    }

    @Test
    @DisplayName("일부만 남았으면 PARTIAL 이고 남은 만큼만 거둘 수 있다")
    void partial() {
        assertThat(RefundHints.judgeInk(60, 1)).isEqualTo(new InkJudgement(InkUse.PARTIAL, 1));
        assertThat(RefundHints.judgeInk(60, 59)).isEqualTo(new InkJudgement(InkUse.PARTIAL, 59));
    }

    @Test
    @DisplayName("음수 잔액은 0으로 본다")
    void negativeBalance() {
        assertThat(RefundHints.judgeInk(10, -3)).isEqualTo(new InkJudgement(InkUse.USED, 0));
    }

    private static final LocalDateTime START = LocalDateTime.of(2026, 12, 1, 10, 0);

    @Test
    @DisplayName("일할: 결제하자마자면 쓴 날 0일, 전액")
    void proRataAtStart() {
        assertThat(RefundHints.proRata(START, START, 7, 1980)).isEqualTo(new ProRata(0, 7, 7, 1980));
    }

    @Test
    @DisplayName("일할: 시작한 날은 쓴 날로 센다 (1초 뒤 = 1일, 24시간 1초 뒤 = 2일)")
    void proRataCountsStartedDays() {
        assertThat(RefundHints.proRata(START, START.plusSeconds(1), 7, 1980)).isEqualTo(new ProRata(1, 7, 6, 1697));   // 1980 × 6 / 7 = 1697.1
        assertThat(RefundHints.proRata(START, START.plusHours(24), 7, 1980)).isEqualTo(new ProRata(1, 7, 6, 1697));
        assertThat(RefundHints.proRata(START, START.plusHours(24).plusSeconds(1), 7, 1980)).isEqualTo(new ProRata(2, 7, 5, 1414));   // 1980 × 5 / 7 = 1414.2
    }

    @Test
    @DisplayName("일할: 1달 상품은 30일로 나눈다")
    void proRataMonth() {
        assertThat(RefundHints.proRata(START, START.plusDays(10), 30, 4950)).isEqualTo(new ProRata(10, 30, 20, 3300));
    }

    @Test
    @DisplayName("일할: 기간이 끝났으면 돌려줄 금액이 없다")
    void proRataAfterEnd() {
        assertThat(RefundHints.proRata(START, START.plusDays(7), 7, 1980)).isEqualTo(new ProRata(7, 7, 0, 0));
        assertThat(RefundHints.proRata(START, START.plusDays(40), 7, 1980)).isEqualTo(new ProRata(7, 7, 0, 0));
    }

    @Test
    @DisplayName("일할: 시작 전이거나 시각을 모르면 쓴 날 0일")
    void proRataBeforeStart() {
        assertThat(RefundHints.proRata(START, START.minusDays(1), 7, 1980)).isEqualTo(new ProRata(0, 7, 7, 1980));
        assertThat(RefundHints.proRata(null, START, 7, 1980)).isEqualTo(new ProRata(0, 7, 7, 1980));
    }
}
