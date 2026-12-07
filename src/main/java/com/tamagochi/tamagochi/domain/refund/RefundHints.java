package com.tamagochi.tamagochi.domain.refund;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 환불 요청을 승인할지 판단할 때 쓰는 어림. 토스는 산 것을 썼는지 모르므로 우리 기록으로 본다.
 * 여기 있는 것은 계산뿐이다 (DB · 시계를 보지 않는다): 값은 환불 처리 화면(관리자)이 채워 부른다.
 */
public final class RefundHints {

    private RefundHints() {
    }

    /** 산 잉크가 남아 있는가 */
    public enum InkUse {
        /** 지금 가진 양이 산 양 이상: 그대로 남아 있다고 본다 */
        UNUSED,
        /** 일부만 남았다 */
        PARTIAL,
        /** 하나도 남지 않았다 */
        USED
    }

    /** 잉크 주문의 판단: 남은 정도와, 지금 거둘 수 있는 양(산 양과 가진 양 가운데 적은 쪽) */
    public record InkJudgement(InkUse hint, int refundableAmount) {
    }

    /**
     * granted: 그 주문이 준 잉크, balance: 지금 지갑에 있는 같은 잉크.
     * 가진 양이 산 양 이상이면 UNUSED, 0이면 USED, 그 사이면 PARTIAL.
     */
    public static InkJudgement judgeInk(int granted, int balance) {
        int g = Math.max(0, granted);
        int b = Math.max(0, balance);
        InkUse hint = b >= g ? InkUse.UNUSED : b == 0 ? InkUse.USED : InkUse.PARTIAL;
        return new InkJudgement(hint, Math.min(g, b));
    }

    /** 정기결제 일할 계산: 쓴 날 / 전체 날, 안 쓴 날, 안 쓴 날만큼의 금액(원, 버림) */
    public record ProRata(int daysUsed, int daysTotal, int daysUnused, int suggestedRefundWon) {
    }

    /**
     * periodStart 에 시작한 daysTotal 일짜리 이용 기간을 at 시각까지 썼을 때의 일할 계산.
     * 시작한 날은 쓴 날로 센다 (1초라도 지났으면 1일, 24시간이 넘으면 2일 …). 기간이 끝났으면 돌려줄 금액은 0원.
     */
    public static ProRata proRata(LocalDateTime periodStart, LocalDateTime at, int daysTotal, int priceWon) {
        int total = Math.max(1, daysTotal);
        long seconds = periodStart == null || at == null ? 0 : Duration.between(periodStart, at).getSeconds();
        long daySeconds = Duration.ofDays(1).getSeconds();
        long used = seconds <= 0 ? 0 : (seconds + daySeconds - 1) / daySeconds;   // 올림
        int daysUsed = (int) Math.min(total, used);
        int daysUnused = total - daysUsed;
        int refund = (int) ((long) Math.max(0, priceWon) * daysUnused / total);
        return new ProRata(daysUsed, total, daysUnused, refund);
    }
}
