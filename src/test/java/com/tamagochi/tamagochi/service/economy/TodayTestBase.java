package com.tamagochi.tamagochi.service.economy;

import com.tamagochi.tamagochi.domain.point.PointTransaction;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.economy.AttendanceStampRepository;
import com.tamagochi.tamagochi.repository.economy.DailyPlayRepository;
import com.tamagochi.tamagochi.repository.economy.QuestClaimRepository;
import com.tamagochi.tamagochi.repository.point.PointTransactionRepository;
import com.tamagochi.tamagochi.repository.point.PointWalletRepository;
import com.tamagochi.tamagochi.service.membership.PainterMembershipService;
import com.tamagochi.tamagochi.service.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

/** 출석 · 퀘스트를 켠 앱 (세 테스트가 같은 앱을 같이 쓴다). 시계는 2026-12-02(수) 12:00 KST 에서 시작한다 */
@SpringBootTest(properties = {"economy.attendance.enabled=true", "economy.quest.enabled=true"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(EconomyTestClock.Config.class)
abstract class TodayTestBase {

    @MockitoBean StringRedisTemplate redisTemplate;
    @MockitoBean PainterMembershipService membershipService;

    @Autowired UserService userService;
    @Autowired PointWalletRepository walletRepository;
    @Autowired PointTransactionRepository transactionRepository;
    @Autowired DailyPlayRepository dailyPlayRepository;
    @Autowired AttendanceStampRepository stampRepository;
    @Autowired QuestClaimRepository claimRepository;
    @Autowired EconomyTestClock clock;

    User user;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void baseSetUp() {
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenReturn(true);
        reset(membershipService);
        clock.now = Instant.parse("2026-12-02T03:00:00Z");
        user = userService.createUser("toss_today_" + System.nanoTime(), "오늘");
    }

    int ink() {
        return walletRepository.findByUserId(user.getId()).orElseThrow().getBalance();
    }

    /** 그 날(한국 날짜)에 이만큼 논 것으로 만든다 */
    void played(String date, int hunts, int spars, int cares) {
        LocalDate day = LocalDate.parse(date);
        LocalDateTime now = LocalDateTime.now(clock);
        dailyPlayRepository.open(user.getId(), day, now);
        dailyPlayRepository.addHunts(user.getId(), day, hunts, now);
        dailyPlayRepository.addSpars(user.getId(), day, spars, now);
        dailyPlayRepository.addCares(user.getId(), day, cares, now);
    }

    boolean hasTransaction(String key) {
        return transactionRepository.findByIdempotencyKey(key).isPresent();
    }

    long transactionsStartingWith(String prefix) {
        return transactionRepository.findAll().stream()
                .map(PointTransaction::getIdempotencyKey)
                .filter(k -> k != null && k.startsWith(prefix))
                .count();
    }
}
