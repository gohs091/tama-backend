package com.tamagochi.tamagochi.service.sticker;

import com.tamagochi.tamagochi.TowerLunchTestSupport.MutableClock;
import com.tamagochi.tamagochi.domain.point.PointWallet;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.point.PointTransactionRepository;
import com.tamagochi.tamagochi.repository.point.PointWalletRepository;
import com.tamagochi.tamagochi.repository.sticker.*;
import com.tamagochi.tamagochi.service.user.UserService;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 스티커 봉지를 켠 앱(메모리 DB)을 띄운다: tamagotchi.sticker.enabled=true, hunt-enabled=true.
 * Redis 는 흉내 낸다(같은 키를 두 번 넣으면 두 번째는 실패 — usePoint 의 중복 막기와 같다). 시계는 옮길 수 있다.
 */
@SpringBootTest(properties = {"tamagotchi.sticker.enabled=true", "tamagotchi.sticker.hunt-enabled=true"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(StickerTestSupport.ClockConfig.class)
abstract class StickerTestSupport {

    @TestConfiguration
    static class ClockConfig {
        @Bean
        @Primary
        MutableClock stickerClock() {
            return new MutableClock();
        }
    }

    @MockitoBean protected StringRedisTemplate redisTemplate;

    @Autowired protected MutableClock clock;
    @Autowired protected UserService userService;
    @Autowired protected StickerService stickerService;
    @Autowired protected PointWalletRepository walletRepository;
    @Autowired protected PointTransactionRepository transactionRepository;
    @Autowired protected StickerAccountRepository accountRepository;
    @Autowired protected StickerStockRepository stockRepository;
    @Autowired protected StickerPackStockRepository packStockRepository;
    @Autowired protected StickerPackOpenRepository openRepository;
    @Autowired protected StickerPackGrantRepository grantRepository;
    @Autowired protected StickerPackCardRepository cardRepository;
    @Autowired protected StickerEventRepository eventRepository;

    protected final Set<String> redisKeys = ConcurrentHashMap.newKeySet();

    @BeforeEach
    @SuppressWarnings("unchecked")
    void redisLikeSetIfAbsent() {
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenAnswer(inv -> redisKeys.add(inv.getArgument(0)));
        stickerService.useRandom(java.util.concurrent.ThreadLocalRandom::current);
    }

    /** 잉크 ink · 붉은 잉크 red 를 가진 새 유저 */
    protected User newUser(int ink, int red) {
        User user = userService.createUser("toss_stk_" + System.nanoTime(), "스티커");
        PointWallet w = walletRepository.findByUserId(user.getId()).orElseThrow();
        w.use(w.getBalance());
        w.charge(ink);
        w.chargeRedInk(red);
        walletRepository.save(w);
        return user;
    }

    protected int ink(User u) {
        return walletRepository.findByUserId(u.getId()).orElseThrow().getBalance();
    }

    /** 잉크 주머니 (사냥 잉크가 쌓이는 곳) */
    protected int pouch(User u) {
        return walletRepository.findByUserId(u.getId()).orElseThrow().pouchAmount();
    }

    protected int red(User u) {
        return walletRepository.findByUserId(u.getId()).orElseThrow().redInkBalance();
    }

    protected int coupons(User u) {
        return packStockRepository.findByUserIdAndPackId(u.getId(), "forest").map(s -> s.getCoupons()).orElse(0);
    }

    protected int sinceTop(User u) {
        return packStockRepository.findByUserIdAndPackId(u.getId(), "forest").map(s -> s.getSinceTop()).orElse(0);
    }

    protected int dust(User u) {
        return accountRepository.findByUserId(u.getId()).map(a -> a.getDust()).orElse(0);
    }

    /** 별가루를 넣는다 (테스트 준비용) */
    protected void giveDust(User u, int n) {
        stickerService.ensureAccount(u.getId());
        var a = accountRepository.findByUserId(u.getId()).orElseThrow();
        a.addDust(n);
        accountRepository.save(a);
    }

    protected static void assertCode(ThrowingCallable call, String code) {
        assertThatThrownBy(call).isInstanceOfSatisfying(CodedException.class, e -> assertThat(e.getCode()).isEqualTo(code));
    }

    protected static String rid() {
        return java.util.UUID.randomUUID().toString();
    }
}
