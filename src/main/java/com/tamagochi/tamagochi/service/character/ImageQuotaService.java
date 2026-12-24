package com.tamagochi.tamagochi.service.character;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.function.BooleanSupplier;

@Service
@RequiredArgsConstructor
@Slf4j
public class ImageQuotaService {

    private final StringRedisTemplate redis;

    @Value("${image.quota-enabled:true}")
    private boolean enabled = true;

    @Value("${image.monthly-limit-per-user:30}")
    private int perUserMonthlyLimit;

    @Value("${image.daily-limit-global:2000}")
    private int globalLimit;

    private static final Duration USER_KEY_TTL = Duration.ofDays(40);
    private static final Duration DAY_KEY_TTL = Duration.ofHours(48);

    public boolean tryAcquire(String tossUserId) {
        return tryAcquire(tossUserId, () -> false);
    }

    public boolean tryAcquire(String tossUserId, BooleanSupplier painter) {
        if (!enabled) return true;

        String userKey = userKey(tossUserId);
        long userCount = increment(userKey, USER_KEY_TTL);
        if (userCount > perUserMonthlyLimit) {
            if (!painter.getAsBoolean()) {
                redis.opsForValue().decrement(userKey);
                log.warn("이미지 생성 유저 한 달 한도 초과 - user: {}, limit: {}", tossUserId, perUserMonthlyLimit);
                return false;
            }
            log.info("이미지 생성 유저 한도 넘김(화가 회원) - user: {}, count: {}", tossUserId, userCount);
        }

        String globalKey = globalKey();
        long globalCount = increment(globalKey, DAY_KEY_TTL);
        if (globalCount > globalLimit) {
            redis.opsForValue().decrement(globalKey);
            redis.opsForValue().decrement(userKey);
            log.error("이미지 생성 전체 일일 한도 초과 - limit: {}", globalLimit);
            return false;
        }
        return true;
    }

    public void release(String tossUserId) {
        if (!enabled || tossUserId == null || tossUserId.isBlank()) return;
        try {
            redis.opsForValue().decrement(userKey(tossUserId));
            redis.opsForValue().decrement(globalKey());
        } catch (RuntimeException e) {
            log.warn("이미지 생성 한도 돌려주기 실패 - user: {}, {}", tossUserId, e.getMessage());
        }
    }

    private static String userKey(String tossUserId) {
        return "imagegen:user:" + tossUserId + ":" + YearMonth.now();
    }

    private static String globalKey() {
        return "imagegen:global:" + LocalDate.now();
    }

    public static final int EVOLVED_BASE_PER_STAGE = 2;

    public boolean tryAcquireEvolved(String tossUserId, String stage) {
        if (!enabled) return true;
        String day = LocalDate.now().toString();
        long count = increment("imagegen:evolved:" + tossUserId + ":" + stage + ":" + day, DAY_KEY_TTL);
        int limit = EVOLVED_BASE_PER_STAGE;
        if (count > limit) {
            log.warn("진화 그림 단계 한도 초과 - user: {}, stage: {}, count: {}, limit: {}", tossUserId, stage, count, limit);
            return false;
        }
        return true;
    }

    private long increment(String key, Duration ttl) {
        Long count = redis.opsForValue().increment(key);
        if (count == null) throw new IllegalStateException("Redis 카운터 증가 실패: " + key);
        if (count == 1L) redis.expire(key, ttl);
        return count;
    }
}
