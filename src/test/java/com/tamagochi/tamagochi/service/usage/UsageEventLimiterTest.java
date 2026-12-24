package com.tamagochi.tamagochi.service.usage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class UsageEventLimiterTest {

    private final AtomicLong now = new AtomicLong(1_766_563_200_000L);
    private final UsageEventLimiter limiter = new UsageEventLimiter(movingClock());

    private Clock movingClock() {
        Clock clock = mock(Clock.class);
        when(clock.millis()).thenAnswer(call -> now.get());
        return clock;
    }

    @Test
    @DisplayName("어느 1분을 잡아도 20번까지만 받고, 첫 호출이 1분을 지나면 다시 받는다")
    void slidingMinute() {
        for (int i = 0; i < UsageEventLimiter.CALLS_PER_WINDOW; i++) {
            assertThat(limiter.tryAcquire(1L)).isTrue();
            now.addAndGet(1000);
        }
        assertThat(limiter.tryAcquire(1L)).isFalse();
        assertThat(limiter.tryAcquire(2L)).isTrue();

        now.addAndGet(39_999);
        assertThat(limiter.tryAcquire(1L)).isFalse();
        now.addAndGet(1);
        assertThat(limiter.tryAcquire(1L)).isTrue();
        assertThat(limiter.tryAcquire(1L)).isFalse();
    }

    @Test
    @DisplayName("1분 넘게 조용한 사용자는 기억에서 지운다")
    void forgetsQuietUsers() {
        for (long id = 1; id <= 100; id++) limiter.tryAcquire(id);
        now.addAndGet(UsageEventLimiter.WINDOW_MILLIS);
        limiter.tryAcquire(1L);
        assertThat(limiter.trackedUsers()).isEqualTo(1);
    }
}
