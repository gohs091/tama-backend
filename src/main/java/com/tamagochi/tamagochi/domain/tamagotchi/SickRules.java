package com.tamagochi.tamagochi.domain.tamagotchi;

import java.time.Duration;

/**
 * 병 (2026-12-04 주인: "알약을 많이 안 먹이면 병에 걸리고, 병은 알약 게이지를 높인 뒤 어느 정도 시간이 지나야 풀려. 그 사이에 침공당하면 아쉬운 거고").
 * 파워가 SICK_BELOW 아래로 내려가면 걸린다. 파워를 MEND_AT 이상으로 올리면 낫기 시작하고, 그때부터 MEND 가 지나야 낫는다
 * (침공 직전에 알약 한 알로 풀 수 없게). 낫는 동안 파워가 다시 SICK_BELOW 아래로 내려가면 처음부터다.
 * 병은 끄적이를 떠나게 하지 않는다 (떠남은 지금까지처럼 파워가 0인 채로 오래 있을 때). 지금은 침공의 기본 숫자만 깎는다 (InvasionRules.sickMul).
 * 숫자는 모두 임시다.
 */
public final class SickRules {

    /** 파워가 이 아래면 병에 걸린다 (DebuffRules.WEAK_BELOW 와 같은 선) */
    public static final int SICK_BELOW = DebuffRules.WEAK_BELOW;
    /** 파워를 이 이상으로 올려야 낫기 시작한다 */
    public static final int MEND_AT = 40;
    /** 낫기 시작한 뒤 이만큼 지나야 낫는다 */
    public static final Duration MEND = Duration.ofMinutes(60);

    /** NONE 건강 · SICK 아픔(알약이 더 필요하다) · MEND 낫는 중(기다리면 낫는다) */
    public enum State { NONE, SICK, MEND }

    /** 지금의 병: 상태와, 낫는 중이면 다 낫기까지 남은 초 */
    public record Sick(State state, long mendLeftSeconds) {
        public static final Sick NONE = new Sick(State.NONE, 0);

        public boolean ill() {
            return state != State.NONE;
        }
    }

    private SickRules() {}
}
