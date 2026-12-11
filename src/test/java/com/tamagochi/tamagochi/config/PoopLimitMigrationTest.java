package com.tamagochi.tamagochi.config;

import com.tamagochi.tamagochi.domain.tamagotchi.VitalsRule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class PoopLimitMigrationTest {

    @Test
    @DisplayName("응가 상한 9: 살아 있는 완성작 전 끄적이 중 9개 이상인 것만 8개로 (떠난 끄적이 · 완성작은 그대로)")
    void clampsOnlyLivingBeforeAdult() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(3);
        VitalsRule rule = new VitalsRule(8, 16, Duration.ofHours(6), 360, 9, Duration.ofMinutes(5));
        assertThat(new PoopLimitMigration(jdbc, rule).clamp()).isEqualTo(3);
        verify(jdbc).update(contains("dead_at IS NULL AND evolution_stage <> 'ADULT' AND poop_count >= ?"), eq(8), eq(9));
    }

    @Test
    @DisplayName("실패해도 서버는 뜬다")
    void failureDoesNotStopStartup() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.update(anyString(), any(Object[].class))).thenThrow(new RuntimeException("no table"));
        new PoopLimitMigration(jdbc, new VitalsRule(8, 16, Duration.ofHours(6), 360, 9, Duration.ofMinutes(5))).run();
    }
}
