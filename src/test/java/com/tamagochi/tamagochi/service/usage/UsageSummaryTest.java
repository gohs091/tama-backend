package com.tamagochi.tamagochi.service.usage;

import com.tamagochi.tamagochi.domain.usage.UsageEvent;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.usage.UsageEventRepository;
import com.tamagochi.tamagochi.service.usage.UsageSummaryService.Cohort;
import com.tamagochi.tamagochi.service.usage.UsageSummaryService.Day;
import com.tamagochi.tamagochi.service.usage.UsageSummaryService.EventCount;
import com.tamagochi.tamagochi.service.usage.UsageSummaryService.Summary;
import com.tamagochi.tamagochi.service.usage.UsageSummaryService.UserLine;
import com.tamagochi.tamagochi.service.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"tamagotchi.admin.key=wiring-test-key", "tamagotchi.invasion.enabled=false"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UsageSummaryTest {

    private static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UsageEventRepository events;
    @Autowired NamedParameterJdbcTemplate jdbc;

    private String prefix;
    private User a;
    private User b;
    private User c;

    @BeforeEach
    void setUp() {
        prefix = "store_" + System.nanoTime() + "_";
        a = userService.createUser(prefix + "a", prefix + "a");
        b = userService.createUser(prefix + "b", prefix + "b");
        c = userService.createUser(prefix + "c", prefix + "c");
    }

    private void event(User user, String name, String kst) {
        long at = OffsetDateTime.parse(kst + "+09:00").toInstant().toEpochMilli();
        events.save(new UsageEvent(user.getId(), name, null, 1L, at));
    }

    private Summary summaryAt(String kst, int days) {
        Instant now = OffsetDateTime.parse(kst + "+09:00").toInstant();
        return new UsageSummaryService(jdbc, Clock.fixed(now, ZoneOffset.UTC)).summary(days, prefix);
    }

    private void threeUsers() {
        event(a, "app_open", "2026-12-01T00:00:00");
        event(a, "round_end", "2026-12-01T23:59:59.999");
        event(a, "app_open", "2026-12-02T00:00:00");
        event(a, "app_open", "2026-12-04T08:59:59");
        event(a, "app_open", "2026-12-08T12:00:00");
        event(a, "app_open", "2026-12-14T12:00:00");
        event(b, "app_open", "2026-12-01T10:00:00");
        event(b, "app_open", "2026-12-04T10:00:00");
        event(c, "app_open", "2026-12-13T10:00:00");
        event(c, "app_open", "2026-12-14T01:00:00");
    }

    @Test
    @DisplayName("날짜별 사용자 · 처음 보인 묶음의 재방문 · 이벤트 수 · 사용자별 한 줄을 KST 하루로 센다")
    void counts() {
        threeUsers();
        Summary s = summaryAt("2026-12-14T23:00:00", 14);

        assertThat(s.from()).isEqualTo(DEC_1);
        assertThat(s.to()).isEqualTo(LocalDate.of(2026, 12, 14));
        assertThat(s.days()).hasSize(14).contains(
                new Day(DEC_1, 2, 2),
                new Day(LocalDate.of(2026, 12, 2), 1, 0),
                new Day(LocalDate.of(2026, 12, 3), 0, 0),
                new Day(LocalDate.of(2026, 12, 4), 2, 0),
                new Day(LocalDate.of(2026, 12, 8), 1, 0),
                new Day(LocalDate.of(2026, 12, 13), 1, 1),
                new Day(LocalDate.of(2026, 12, 14), 2, 0));
        assertThat(s.cohorts()).containsExactly(
                new Cohort(DEC_1, 2, 1L, 2L, 1L, 1L),
                new Cohort(LocalDate.of(2026, 12, 13), 1, 1L, null, null, null));
        assertThat(s.events()).containsExactly(new EventCount("app_open", 9, 3), new EventCount("round_end", 1, 1));
        assertThat(s.users()).containsExactly(
                new UserLine(a.getId(), DEC_1, LocalDate.of(2026, 12, 14), 5, 6),
                new UserLine(c.getId(), LocalDate.of(2026, 12, 13), LocalDate.of(2026, 12, 14), 2, 2),
                new UserLine(b.getId(), DEC_1, LocalDate.of(2026, 12, 4), 2, 2));
    }

    @Test
    @DisplayName("기간 전에 처음 보인 사용자는 새 사용자로 세지 않고, 기간 안에 기록이 없는 사용자는 줄에서 빠진다")
    void window() {
        threeUsers();
        Summary s = summaryAt("2026-12-14T23:00:00", 2);

        assertThat(s.days()).containsExactly(new Day(LocalDate.of(2026, 12, 13), 1, 1), new Day(LocalDate.of(2026, 12, 14), 2, 0));
        assertThat(s.cohorts()).extracting(Cohort::firstDate).containsExactly(LocalDate.of(2026, 12, 13));
        assertThat(s.events()).containsExactly(new EventCount("app_open", 3, 2));
        assertThat(s.users()).extracting(UserLine::userId).containsExactly(a.getId(), c.getId());
        assertThat(s.users().get(0).firstDate()).isEqualTo(DEC_1);
    }

    @Test
    @DisplayName("관리자 키가 없거나 틀리면 403, 맞으면 앞머리로 거른 요약을 준다")
    void adminOnly() throws Exception {
        mvc.perform(get("/api/admin/usage-summary")).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/usage-summary").header("X-Admin-Key", "wrong")).andExpect(status().isForbidden());

        long now = System.currentTimeMillis();
        events.save(new UsageEvent(a.getId(), "app_open", null, now, now));
        User toss = userService.createUser("toss_" + prefix, "toss_" + prefix);
        events.save(new UsageEvent(toss.getId(), "app_open", null, now, now));

        mvc.perform(get("/api/admin/usage-summary").param("days", "14").param("prefix", prefix).header("X-Admin-Key", "wiring-test-key"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days.length()").value(14))
                .andExpect(jsonPath("$.days[0].date").isString())
                .andExpect(jsonPath("$.events[0].name").value("app_open"))
                .andExpect(jsonPath("$.events[0].count").value(1))
                .andExpect(jsonPath("$.users.length()").value(1))
                .andExpect(jsonPath("$.users[0].userId").value(a.getId()));
        mvc.perform(get("/api/admin/usage-summary").header("X-Admin-Key", "wiring-test-key"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.users[?(@.userId==" + toss.getId() + ")]").isNotEmpty());
        mvc.perform(get("/api/admin/usage-summary").param("days", "0").header("X-Admin-Key", "wiring-test-key"))
                .andExpect(status().isBadRequest());
    }
}
