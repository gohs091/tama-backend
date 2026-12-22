package com.tamagochi.tamagochi.domain.tamagotchi;

import java.time.Duration;

public final class SickRules {
    public static final int SICK_BELOW = DebuffRules.WEAK_BELOW;
    public static final int MEND_AT = 40;
    public static final Duration MEND = Duration.ofMinutes(60);

    public enum State { NONE, SICK, MEND }

    public record Sick(State state, long mendLeftSeconds) {
        public static final Sick NONE = new Sick(State.NONE, 0);

        public boolean ill() {
            return state != State.NONE;
        }
    }

    private SickRules() {}
}
