package com.tamagochi.tamagochi.service.point;

import com.tamagochi.tamagochi.domain.economy.EconomyRules;
import com.tamagochi.tamagochi.domain.point.PointTransaction;
import com.tamagochi.tamagochi.domain.point.PointWallet;
import com.tamagochi.tamagochi.domain.point.TransactionType;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.point.PointTransactionRepository;
import com.tamagochi.tamagochi.repository.point.PointWalletRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 잉크 주머니 정산: 그대로 · 광고 3배, 광고 정산은 혼자 보는 광고 보상과 하루 횟수 · 대기 시간을 나눠 쓴다,
 * 막히면 주머니를 비우지 않는다, 같은 requestId 는 한 번만, 빈 주머니는 POUCH_EMPTY.
 * Redis 는 메모리 표로 흉내 낸다 (setIfAbsent · increment · get · delete · getExpire 가 실제처럼 이어진다)
 */
@SuppressWarnings("unchecked")
class InkPouchServiceTest {

    private final Map<String, String> redisValues = new HashMap<>();
    private final Set<String> withTtl = new HashSet<>();
    private final Map<String, PointTransaction> transactions = new HashMap<>();
    private PointService pointService;
    private InkPouchService pouchService;
    private PointWallet wallet;
    private User user;

    @BeforeEach
    void setUp() {
        RedisTemplate<String, String> redis = mock(RedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenAnswer(i -> {
            String key = i.getArgument(0);
            if (redisValues.containsKey(key)) return false;
            redisValues.put(key, i.getArgument(1));
            withTtl.add(key);
            return true;
        });
        when(ops.increment(anyString())).thenAnswer(i -> {
            String key = i.getArgument(0);
            long next = Long.parseLong(redisValues.getOrDefault(key, "0")) + 1;
            redisValues.put(key, String.valueOf(next));
            return next;
        });
        when(ops.get(anyString())).thenAnswer(i -> redisValues.get((String) i.getArgument(0)));
        when(redis.delete(anyString())).thenAnswer(i -> {
            withTtl.remove((String) i.getArgument(0));
            return redisValues.remove((String) i.getArgument(0)) != null;
        });
        when(redis.getExpire(anyString(), eq(TimeUnit.SECONDS)))
                .thenAnswer(i -> withTtl.contains((String) i.getArgument(0)) ? 300L : -2L);

        PointWalletRepository walletRepository = mock(PointWalletRepository.class);
        PointTransactionRepository transactionRepository = mock(PointTransactionRepository.class);
        user = User.builder().id(1L).tossUserId("toss_u1").nickname("u1").build();
        wallet = PointWallet.builder().user(user).balance(0).build();
        when(walletRepository.findByUserId(1L)).thenReturn(Optional.of(wallet));
        when(transactionRepository.findByIdempotencyKey(anyString()))
                .thenAnswer(i -> Optional.ofNullable(transactions.get((String) i.getArgument(0))));
        when(transactionRepository.save(any(PointTransaction.class))).thenAnswer(i -> {
            PointTransaction t = i.getArgument(0);
            transactions.put(t.getIdempotencyKey(), t);
            return t;
        });

        pointService = new PointService(walletRepository, transactionRepository, redis, mock(IapOrderVerifier.class));
        pouchService = new InkPouchService(walletRepository, transactionRepository, pointService, EconomyRules.legacy());
    }

    /** 혼자 보는 광고의 대기 시간이 지난 것으로 만든다 */
    private void cooldownPassed() {
        redisValues.remove("point:ad-cooldown:1");
        withTtl.remove("point:ad-cooldown:1");
    }

    @Test
    @DisplayName("사냥 몫은 주머니에 쌓이고 상한에서 잘린다 (지갑은 그대로)")
    void fillCaps() {
        InkPouchService.Fill f = pouchService.fill(1L, 5);
        assertThat(f).isEqualTo(new InkPouchService.Fill(5, 5, 100, false));
        wallet.addToPouch(90, 100);
        assertThat(pouchService.fill(1L, 10)).isEqualTo(new InkPouchService.Fill(5, 100, 100, true));
        assertThat(pouchService.fill(1L, 10)).isEqualTo(new InkPouchService.Fill(0, 100, 100, true));
        assertThat(wallet.getBalance()).isZero();
    }

    @Test
    @DisplayName("그대로 정산: 주머니만큼 검은 잉크, 주머니는 0, 광고 횟수는 쓰지 않는다")
    void settlePlain() {
        wallet.addToPouch(40, 100);

        InkPouchService.SettleResult r = pouchService.settle(user, false, "r1", null);

        assertThat(r.settled()).isEqualTo(40);
        assertThat(r.balance()).isEqualTo(40);
        assertThat(wallet.getBalance()).isEqualTo(40);
        assertThat(wallet.pouchAmount()).isZero();
        assertThat(r.pouch().amount()).isZero();
        assertThat(r.pouch().full()).isFalse();
        assertThat(r.pouch().adRemaining()).isEqualTo(10);
        assertThat(r.pouch().adNextAt()).isZero();
        PointTransaction t = transactions.get("pouch-r1");
        assertThat(t.getType()).isEqualTo(TransactionType.EARN);
        assertThat(t.getAmount()).isEqualTo(40);
        assertThat(t.getCurrency()).isNull();   // 검은 잉크
    }

    @Test
    @DisplayName("광고 정산: 주머니의 3배, 광고 보상 한 번으로 센다 (대기 시간 시작 · 오늘 남은 횟수 -1)")
    void settleWithAd() {
        wallet.addToPouch(40, 100);
        long before = System.currentTimeMillis();

        InkPouchService.SettleResult r = pouchService.settle(user, true, "r1", 20_000L);

        assertThat(r.settled()).isEqualTo(120);
        assertThat(wallet.getBalance()).isEqualTo(120);
        assertThat(wallet.pouchAmount()).isZero();
        assertThat(r.pouch().adMultiplier()).isEqualTo(3);
        assertThat(r.pouch().adRemaining()).isEqualTo(9);
        assertThat(r.pouch().adNextAt()).isGreaterThanOrEqualTo(before + 299_000L);
        assertThat(r.pouch().adNextInSeconds()).isBetween(299L, 300L);
        assertThat(pointService.adRewardStatus(user).remainingToday()).isEqualTo(9);   // 혼자 보는 광고 쪽에도 보인다
    }

    @Test
    @DisplayName("혼자 보는 광고와 주머니 광고 정산은 하루 10번을 같이 쓴다: 다 쓰면 AD_DAILY_LIMIT, 주머니는 그대로")
    void dailyLimitShared() {
        for (int i = 0; i < 9; i++) {
            pointService.earnAdReward(user, "ad-" + i, 20_000L);
            cooldownPassed();
        }
        wallet.addToPouch(30, 100);
        assertThat(pouchService.settle(user, true, "r1", 20_000L).settled()).isEqualTo(90);   // 10번째
        cooldownPassed();
        assertThatThrownBy(() -> pointService.earnAdReward(user, "ad-10", 20_000L))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("모두 받았어요");

        wallet.addToPouch(20, 100);
        int balance = wallet.getBalance();
        assertThatThrownBy(() -> pouchService.settle(user, true, "r2", 20_000L))
                .isInstanceOf(CodedException.class)
                .satisfies(e -> assertThat(((CodedException) e).getCode()).isEqualTo("AD_DAILY_LIMIT"));
        assertThat(wallet.pouchAmount()).isEqualTo(20);
        assertThat(wallet.getBalance()).isEqualTo(balance);
        assertThat(transactions).doesNotContainKey("pouch-r2");

        InkPouchService.PouchView v = pouchService.view(user);
        assertThat(v.adRemaining()).isZero();
        assertThat(v.adNextAt()).isGreaterThan(System.currentTimeMillis());   // 내일 0시(KST)

        assertThat(pouchService.settle(user, false, "r3", null).settled()).isEqualTo(20);   // 앱은 그대로 받기로 넘어간다
    }

    @Test
    @DisplayName("혼자 보는 광고를 받은 직후의 광고 정산은 AD_COOLDOWN, 주머니는 그대로")
    void cooldownBlocksWithoutEmptying() {
        pointService.earnAdReward(user, "ad-1", 20_000L);
        wallet.addToPouch(50, 100);

        assertThatThrownBy(() -> pouchService.settle(user, true, "r1", 20_000L))
                .isInstanceOf(CodedException.class)
                .satisfies(e -> assertThat(((CodedException) e).getCode()).isEqualTo("AD_COOLDOWN"));
        assertThat(wallet.pouchAmount()).isEqualTo(50);
        assertThat(wallet.getBalance()).isEqualTo(200);
        assertThat(pointService.adRewardStatus(user).remainingToday()).isEqualTo(9);   // 막힌 정산은 횟수를 쓰지 않는다
    }

    @Test
    @DisplayName("주머니 광고 정산 직후에는 혼자 보는 광고도 기다린다")
    void settleStartsCooldownForStandaloneAd() {
        wallet.addToPouch(10, 100);
        pouchService.settle(user, true, "r1", 20_000L);
        assertThatThrownBy(() -> pointService.earnAdReward(user, "ad-1", 20_000L))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("잠시 후");
    }

    @Test
    @DisplayName("최소 시청 시간을 켜면 짧게 본 광고 정산은 AD_SHORT_WATCH, 주머니는 그대로")
    void shortWatch() {
        ReflectionTestUtils.setField(pointService, "adMinWatchMs", 5000L);
        wallet.addToPouch(10, 100);
        assertThatThrownBy(() -> pouchService.settle(user, true, "r1", 1200L))
                .isInstanceOf(CodedException.class)
                .satisfies(e -> assertThat(((CodedException) e).getCode()).isEqualTo("AD_SHORT_WATCH"));
        assertThat(wallet.pouchAmount()).isEqualTo(10);
        assertThat(redisValues).doesNotContainKey("point:ad-cooldown:1");
    }

    @Test
    @DisplayName("같은 requestId 를 다시 보내면 또 주지 않고 처음 받은 양을 돌려준다 (광고 정산은 대기 시간에 걸리지도 않는다)")
    void idempotent() {
        wallet.addToPouch(40, 100);
        InkPouchService.SettleResult first = pouchService.settle(user, true, "r1", 20_000L);
        wallet.addToPouch(5, 100);   // 그 사이 한 마리 더 잡았다

        InkPouchService.SettleResult again = pouchService.settle(user, true, "r1", 20_000L);

        assertThat(again.settled()).isEqualTo(first.settled()).isEqualTo(120);
        assertThat(again.balance()).isEqualTo(120);
        assertThat(wallet.getBalance()).isEqualTo(120);
        assertThat(wallet.pouchAmount()).isEqualTo(5);   // 새로 쌓인 것은 건드리지 않는다
        assertThat(again.pouch().adRemaining()).isEqualTo(9);   // 광고 횟수를 또 쓰지 않았다

        InkPouchService.SettleResult plainAgain = pouchService.settle(user, false, "r1", null);
        assertThat(plainAgain.settled()).isEqualTo(120);
        assertThat(wallet.getBalance()).isEqualTo(120);
    }

    @Test
    @DisplayName("빈 주머니는 POUCH_EMPTY, 광고 횟수도 쓰지 않는다")
    void emptyPouch() {
        assertThatThrownBy(() -> pouchService.settle(user, true, "r1", 20_000L))
                .isInstanceOf(CodedException.class)
                .satisfies(e -> assertThat(((CodedException) e).getCode()).isEqualTo("POUCH_EMPTY"));
        assertThatThrownBy(() -> pouchService.settle(user, false, "r2", null))
                .isInstanceOf(CodedException.class)
                .satisfies(e -> assertThat(((CodedException) e).getCode()).isEqualTo("POUCH_EMPTY"));
        assertThat(pointService.adRewardStatus(user).remainingToday()).isEqualTo(10);
        assertThat(redisValues).doesNotContainKey("point:ad-cooldown:1");
    }

    @Test
    @DisplayName("requestId 가 없으면 거절한다")
    void requestIdRequired() {
        wallet.addToPouch(10, 100);
        assertThatThrownBy(() -> pouchService.settle(user, false, " ", null)).isInstanceOf(IllegalArgumentException.class);
        assertThat(wallet.pouchAmount()).isEqualTo(10);
    }
}
