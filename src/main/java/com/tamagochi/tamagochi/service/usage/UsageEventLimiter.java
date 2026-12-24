package com.tamagochi.tamagochi.service.usage;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

@Component
public class UsageEventLimiter {

    static final int CALLS_PER_WINDOW = 20;
    static final long WINDOW_MILLIS = 60_000;

    private final Clock clock;
    private final Map<Long, Deque<Long>> callsByUser = new HashMap<>();
    private long sweptAt;

    public UsageEventLimiter(Clock clock) {
        this.clock = clock;
    }

    public synchronized boolean tryAcquire(Long userId) {
        long now = clock.millis();
        if (now - sweptAt >= WINDOW_MILLIS) {
            callsByUser.values().removeIf(calls -> now - calls.peekLast() >= WINDOW_MILLIS);
            sweptAt = now;
        }
        Deque<Long> calls = callsByUser.computeIfAbsent(userId, id -> new ArrayDeque<>());
        while (!calls.isEmpty() && now - calls.peekFirst() >= WINDOW_MILLIS) calls.pollFirst();
        if (calls.size() >= CALLS_PER_WINDOW) return false;
        calls.addLast(now);
        return true;
    }

    synchronized int trackedUsers() {
        return callsByUser.size();
    }
}
