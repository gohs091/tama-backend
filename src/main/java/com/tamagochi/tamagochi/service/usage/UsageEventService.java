package com.tamagochi.tamagochi.service.usage;

import com.fasterxml.jackson.databind.JsonNode;
import com.tamagochi.tamagochi.domain.usage.UsageEvent;
import com.tamagochi.tamagochi.exception.TooManyRequestsException;
import com.tamagochi.tamagochi.repository.usage.UsageEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class UsageEventService {

    static final int EVENTS_MAX = 50;
    private static final Pattern NAME = Pattern.compile("[a-z0-9_]{1," + UsageEvent.NAME_MAX + "}");

    private final UsageEventRepository events;
    private final UsageEventLimiter limiter;
    private final Clock clock;

    public void record(Long userId, JsonNode body) {
        if (!limiter.tryAcquire(userId)) {
            throw new TooManyRequestsException("사용 기록을 너무 자주 보냈어요. 잠시 뒤에 다시 보내 주세요.");
        }
        JsonNode items = body.path("events");
        if (!items.isArray() || items.isEmpty() || items.size() > EVENTS_MAX) {
            throw new IllegalArgumentException("사용 기록은 한 번에 1~" + EVENTS_MAX + "개까지 보낼 수 있어요.");
        }
        long receivedAt = clock.millis();
        List<UsageEvent> rows = new ArrayList<>();
        for (JsonNode item : items) {
            rows.add(new UsageEvent(userId, name(item.path("name")), props(item.path("props")), deviceAt(item.path("at")), receivedAt));
        }
        events.saveAll(rows);
    }

    private static String name(JsonNode node) {
        if (!node.isTextual() || !NAME.matcher(node.textValue()).matches()) {
            throw new IllegalArgumentException("사용 기록 이름은 영문 소문자 · 숫자 · 밑줄 1~" + UsageEvent.NAME_MAX + "자여야 해요.");
        }
        return node.textValue();
    }

    private static long deviceAt(JsonNode node) {
        if (!node.isIntegralNumber() || !node.canConvertToLong() || node.longValue() <= 0) {
            throw new IllegalArgumentException("사용 기록 시각이 올바르지 않아요.");
        }
        return node.longValue();
    }

    private static String props(JsonNode node) {
        if (node.isMissingNode() || node.isNull()) return null;
        if (!node.isObject()) throw new IllegalArgumentException("사용 기록의 props 는 객체여야 해요.");
        for (JsonNode value : node) {
            if (!value.isTextual() && !value.isNumber() && !value.isBoolean()) {
                throw new IllegalArgumentException("사용 기록의 props 값은 문자열 · 숫자 · 불리언만 넣을 수 있어요.");
            }
        }
        String json = node.toString();
        if (json.length() > UsageEvent.PROPS_MAX) {
            throw new IllegalArgumentException("사용 기록의 props 는 " + UsageEvent.PROPS_MAX + "자까지예요.");
        }
        return json;
    }
}
