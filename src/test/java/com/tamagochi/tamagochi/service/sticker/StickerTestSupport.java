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
