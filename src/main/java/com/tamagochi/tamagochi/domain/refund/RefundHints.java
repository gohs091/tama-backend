package com.tamagochi.tamagochi.domain.refund;

import java.time.Duration;
import java.time.LocalDateTime;

public final class RefundHints {

    private RefundHints() {
    }

    public enum InkUse {
        UNUSED,
        PARTIAL,
        USED
    }

    public record InkJudgement(InkUse hint, int refundableAmount) {
    }

    public static InkJudgement judgeInk(int granted, int balance) {
        int g = Math.max(0, granted);
        int b = Math.max(0, balance);
        InkUse hint = b >= g ? InkUse.UNUSED : b == 0 ? InkUse.USED : InkUse.PARTIAL;
        return new InkJudgement(hint, Math.min(g, b));
    }

    public record ProRata(int daysUsed, int daysTotal, int daysUnused, int suggestedRefundWon) {
    }

    public static ProRata proRata(LocalDateTime periodStart, LocalDateTime at, int daysTotal, int priceWon) {
        int total = Math.max(1, daysTotal);
        long seconds = periodStart == null || at == null ? 0 : Duration.between(periodStart, at).getSeconds();
        long daySeconds = Duration.ofDays(1).getSeconds();
        long used = seconds <= 0 ? 0 : (seconds + daySeconds - 1) / daySeconds;
        int daysUsed = (int) Math.min(total, used);
        int daysUnused = total - daysUsed;
        int refund = (int) ((long) Math.max(0, priceWon) * daysUnused / total);
        return new ProRata(daysUsed, total, daysUnused, refund);
    }
}
