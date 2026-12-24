package com.tamagochi.tamagochi.service.usage;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class UsageSummaryService {

    static final int DAYS_MAX = 365;
    static final int USERS_MAX = 200;

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private static final String MATCHED = """
            SELECT e.user_id, e.name, e.received_at, FLOOR((e.received_at + 32400000) / 86400000) AS kst_day
            FROM usage_event e JOIN users u ON u.id = e.user_id
            WHERE LEFT(u.toss_user_id, CHAR_LENGTH(:prefix)) = :prefix
            """;

    private static final String ACTIVE_BY_DAY = """
            SELECT m.kst_day, COUNT(DISTINCT m.user_id) AS users
            FROM (%s) m WHERE m.received_at >= :from GROUP BY m.kst_day
            """.formatted(MATCHED);

    private static final String COHORTS = """
            SELECT f.first_day, COUNT(DISTINCT f.user_id) AS users,
                   COUNT(DISTINCT CASE WHEN v.kst_day = f.first_day + 1 THEN f.user_id END) AS day1,
                   COUNT(DISTINCT CASE WHEN v.kst_day = f.first_day + 3 THEN f.user_id END) AS day3,
                   COUNT(DISTINCT CASE WHEN v.kst_day = f.first_day + 7 THEN f.user_id END) AS day7,
                   COUNT(DISTINCT CASE WHEN v.kst_day = f.first_day + 13 THEN f.user_id END) AS day13
            FROM (SELECT m.user_id, MIN(m.kst_day) AS first_day FROM (%1$s) m GROUP BY m.user_id) f
            JOIN (SELECT DISTINCT m.user_id, m.kst_day FROM (%1$s) m) v ON v.user_id = f.user_id
            WHERE f.first_day >= :fromDay
            GROUP BY f.first_day ORDER BY f.first_day
            """.formatted(MATCHED);

    private static final String BY_NAME = """
            SELECT m.name, COUNT(*) AS times, COUNT(DISTINCT m.user_id) AS users
            FROM (%s) m WHERE m.received_at >= :from GROUP BY m.name ORDER BY times DESC, m.name
            """.formatted(MATCHED);

    private static final String BY_USER = """
            SELECT m.user_id, MIN(m.kst_day) AS first_day, MAX(m.kst_day) AS last_day,
                   COUNT(DISTINCT m.kst_day) AS active_days, COUNT(*) AS times
            FROM (%s) m GROUP BY m.user_id HAVING MAX(m.received_at) >= :from
            ORDER BY MAX(m.received_at) DESC, m.user_id LIMIT %d
            """.formatted(MATCHED, USERS_MAX);

    private final NamedParameterJdbcTemplate jdbc;
    private final Clock clock;

    public record Day(LocalDate date, long activeUsers, long newUsers) {
    }

    public record Cohort(LocalDate firstDate, long users, Long day1, Long day3, Long day7, Long day13) {
    }

    public record EventCount(String name, long count, long users) {
    }

    public record UserLine(long userId, LocalDate firstDate, LocalDate lastDate, long activeDays, long events) {
    }

    public record Summary(LocalDate from, LocalDate to, String prefix, List<Day> days, List<Cohort> cohorts,
                          List<EventCount> events, List<UserLine> users) {
    }

    @Transactional(readOnly = true)
    public Summary summary(int days, String prefix) {
        if (days < 1 || days > DAYS_MAX) {
            throw new IllegalArgumentException("days 는 1~" + DAYS_MAX + " 사이여야 해요.");
        }
        String userPrefix = prefix == null ? "" : prefix;
        LocalDate today = LocalDate.ofInstant(clock.instant(), KST);
        LocalDate from = today.minusDays(days - 1L);
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("prefix", userPrefix)
                .addValue("from", from.atStartOfDay(KST).toInstant().toEpochMilli())
                .addValue("fromDay", from.toEpochDay());

        Map<LocalDate, Long> active = new HashMap<>();
        jdbc.query(ACTIVE_BY_DAY, params, rs -> {
            active.put(LocalDate.ofEpochDay(rs.getLong("kst_day")), rs.getLong("users"));
        });
        List<Cohort> cohorts = jdbc.query(COHORTS, params, (rs, i) -> {
            LocalDate first = LocalDate.ofEpochDay(rs.getLong("first_day"));
            return new Cohort(first, rs.getLong("users"),
                    returned(first, 1, today, rs.getLong("day1")),
                    returned(first, 3, today, rs.getLong("day3")),
                    returned(first, 7, today, rs.getLong("day7")),
                    returned(first, 13, today, rs.getLong("day13")));
        });
        Map<LocalDate, Long> fresh = new HashMap<>();
        cohorts.forEach(c -> fresh.put(c.firstDate(), c.users()));
        List<Day> byDay = from.datesUntil(today.plusDays(1))
                .map(d -> new Day(d, active.getOrDefault(d, 0L), fresh.getOrDefault(d, 0L)))
                .toList();
        List<EventCount> byName = jdbc.query(BY_NAME, params,
                (rs, i) -> new EventCount(rs.getString("name"), rs.getLong("times"), rs.getLong("users")));
        List<UserLine> byUser = jdbc.query(BY_USER, params,
                (rs, i) -> new UserLine(rs.getLong("user_id"), LocalDate.ofEpochDay(rs.getLong("first_day")),
                        LocalDate.ofEpochDay(rs.getLong("last_day")), rs.getLong("active_days"), rs.getLong("times")));
        return new Summary(from, today, userPrefix, byDay, cohorts, byName, byUser);
    }

    private static Long returned(LocalDate first, int after, LocalDate today, long users) {
        return first.plusDays(after).isAfter(today) ? null : users;
    }
}
