package com.tamagochi.tamagochi.service.point;

import com.tamagochi.tamagochi.domain.point.IapProduct;
import com.tamagochi.tamagochi.domain.point.InkExchange;
import com.tamagochi.tamagochi.domain.point.PointTransaction;
import com.tamagochi.tamagochi.domain.point.PointWallet;
import com.tamagochi.tamagochi.domain.point.TransactionStatus;
import com.tamagochi.tamagochi.domain.point.TransactionType;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.point.PointTransactionRepository;
import com.tamagochi.tamagochi.repository.point.PointWalletRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
@Slf4j
public class PointService {

    private final PointWalletRepository pointWalletRepository;
    private final PointTransactionRepository pointTransactionRepository;
    private final RedisTemplate<String, String> redisTemplate;
    private final IapOrderVerifier iapOrderVerifier;

    private static final String IDEMPOTENCY_KEY_PREFIX = "point:idempotency:";
    public static final String IAP_KEY_PREFIX = "iap-";
    private static final String EXCHANGE_KEY_PREFIX = "exchange-";
    public static final String RED_USE_KEY_PREFIX = "reduse-";
    private static final long IDEMPOTENCY_TTL = 24 * 60 * 60;

    @Value("${point.ad-reward.amount:200}")
    private int adRewardAmount = 200;
    @Value("${point.ad-reward.daily-limit:10}")
    private int adDailyLimit = 10;
    @Value("${point.ad-reward.cooldown-seconds:300}")
    private long adCooldownSeconds = 300;
    @Value("${point.ad-reward.min-watch-ms:0}")
    private long adMinWatchMs = 0;
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final String AD_COOLDOWN_KEY_PREFIX = "point:ad-cooldown:";
    private static final String AD_DAILY_COUNT_KEY_PREFIX = "point:ad-count:";

    @Transactional
    public PointTransaction earnPoint(User user, int amount, String idempotencyKey) {
        return earn(user, amount, idempotencyKey, false);
    }

    private PointTransaction earn(User user, int amount, String idempotencyKey, boolean redInk) {
        String redisKey = IDEMPOTENCY_KEY_PREFIX + idempotencyKey;
        Boolean isNew = redisTemplate.opsForValue()
                .setIfAbsent(redisKey, "processing", IDEMPOTENCY_TTL, TimeUnit.SECONDS);

        if (Boolean.FALSE.equals(isNew)) {
            throw new IllegalStateException("이미 처리된 요청입니다.");
        }

        if (pointTransactionRepository.findByIdempotencyKey(idempotencyKey).isPresent()) {
            redisTemplate.delete(redisKey);
            throw new IllegalStateException("이미 처리된 요청입니다.");
        }

        return credit(user, amount, idempotencyKey, redInk);
    }

    @Transactional
    public boolean earnOnce(User user, int amount, String idempotencyKey, boolean redInk) {
        if (pointTransactionRepository.findByIdempotencyKey(idempotencyKey).isPresent()) return false;
        credit(user, amount, idempotencyKey, redInk);
        return true;
    }

    private PointTransaction credit(User user, int amount, String idempotencyKey, boolean redInk) {
        PointWallet wallet = pointWalletRepository.findByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("지갑이 존재하지 않습니다."));
        if (redInk) wallet.chargeRedInk(amount);
        else wallet.charge(amount);

        PointTransaction transaction = PointTransaction.builder()
                .user(user)
                .idempotencyKey(idempotencyKey)
                .type(TransactionType.EARN)
                .amount(amount)
                .status(TransactionStatus.SUCCESS)
                .currency(redInk ? PointTransaction.RED_INK : null)
                .build();

        return pointTransactionRepository.save(transaction);
    }

    @Transactional
    public PointTransaction earnAdReward(User user, String idempotencyKey, Long watchMs) {
        log.info("광고 보상 요청 - userId: {}, watchMs: {}", user.getId(), watchMs);
        AdBlock block = takeAdSlot(user, watchMs);
        if (block != null) {
            throw new IllegalStateException(block.message());
        }

        return earnPoint(user, adRewardAmount, idempotencyKey);
    }

    public enum AdBlock {
        SHORT_WATCH("AD_SHORT_WATCH", "광고를 끝까지 봐야 잉크를 받을 수 있어요."),
        COOLDOWN("AD_COOLDOWN", "잠시 후에 다시 받을 수 있어요."),
        DAILY_LIMIT("AD_DAILY_LIMIT", "오늘 받을 수 있는 광고 보상을 모두 받았어요.");

        private final String code;
        private final String message;

        AdBlock(String code, String message) {
            this.code = code;
            this.message = message;
        }

        public String code() { return code; }

        public String message() { return message; }
    }

    public boolean watchedTooShort(Long watchMs) {
        return adMinWatchMs > 0 && watchMs != null && watchMs < adMinWatchMs;
    }

    AdBlock takeAdSlot(User user, Long watchMs) {
        if (watchedTooShort(watchMs)) {
            return AdBlock.SHORT_WATCH;
        }

        String cooldownKey = AD_COOLDOWN_KEY_PREFIX + user.getId();
        Boolean passed = redisTemplate.opsForValue()
                .setIfAbsent(cooldownKey, "1", adCooldownSeconds, TimeUnit.SECONDS);
        if (Boolean.FALSE.equals(passed)) {
            return AdBlock.COOLDOWN;
        }

        String countKey = adCountKey(user);
        Long count = redisTemplate.opsForValue().increment(countKey);
        if (count != null && count == 1L) {
            redisTemplate.expire(countKey, 25, TimeUnit.HOURS);
        }
        if (count != null && count > adDailyLimit) {
            redisTemplate.delete(cooldownKey);
            return AdBlock.DAILY_LIMIT;
        }
        return null;
    }

    private String adCountKey(User user) {
        return AD_DAILY_COUNT_KEY_PREFIX + user.getId() + ":" + LocalDate.now(KST);
    }

    public AdRewardStatus adRewardStatus(User user) {
        Long ttl = redisTemplate.getExpire(AD_COOLDOWN_KEY_PREFIX + user.getId(), TimeUnit.SECONDS);
        int nextInSeconds = ttl != null && ttl > 0 ? ttl.intValue() : 0;
        String used = redisTemplate.opsForValue().get(adCountKey(user));
        int usedToday = 0;
        try {
            usedToday = used == null ? 0 : Integer.parseInt(used);
        } catch (NumberFormatException ignored) {
        }
        return new AdRewardStatus(adRewardAmount, adDailyLimit, Math.max(0, adDailyLimit - usedToday), nextInSeconds);
    }

    public record AdRewardStatus(int amount, int dailyLimit, int remainingToday, int nextInSeconds) {
    }

    @Transactional
    public PointTransaction purchasePoint(User user, String orderId, String sku, boolean knowsRedInk) {
        if (orderId == null || orderId.isBlank() || orderId.length() > 100) {
            throw new IllegalArgumentException("주문 번호가 올바르지 않습니다.");
        }
        IapProduct product = IapProduct.findBySku(sku)
                .orElseThrow(() -> new IllegalArgumentException("알 수 없는 상품입니다."));

        String idempotencyKey = IAP_KEY_PREFIX + orderId;
        PointTransaction existing = pointTransactionRepository.findByIdempotencyKey(idempotencyKey).orElse(null);
        if (existing != null) {
            if (!existing.getUser().getId().equals(user.getId())) {
                throw new IllegalStateException("다른 유저의 주문입니다.");
            }
            return existing;
        }

        if (!iapOrderVerifier.isPaid(orderId, sku)) {
            throw new IllegalStateException("결제가 확인되지 않은 주문입니다.");
        }
        return knowsRedInk
                ? earn(user, product.getRedInk(), idempotencyKey, true)
                : earn(user, product.getLegacyPoints(), idempotencyKey, false);
    }

    @Transactional
    public void useRedInk(User user, int amount, String key) {
        if (amount <= 0) throw new IllegalArgumentException("쓸 양이 올바르지 않습니다.");
        if (key == null || key.isBlank() || key.length() > 80) throw new IllegalArgumentException("요청 번호가 올바르지 않습니다.");
        PointWallet wallet = pointWalletRepository.findByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("지갑이 존재하지 않습니다."));
        String spendKey = RED_USE_KEY_PREFIX + key;
        PointTransaction existing = pointTransactionRepository.findByIdempotencyKey(spendKey).orElse(null);
        if (existing != null) {
            if (!existing.getUser().getId().equals(user.getId())) throw new IllegalStateException("다른 유저의 요청입니다.");
            return;
        }
        wallet.useRedInk(amount);
        pointTransactionRepository.save(PointTransaction.builder()
                .user(user)
                .idempotencyKey(spendKey)
                .type(TransactionType.USE)
                .amount(amount)
                .status(TransactionStatus.SUCCESS)
                .currency(PointTransaction.RED_INK)
                .build());
    }

    @Transactional
    public PointWallet exchangeInk(User user, String packId, String requestId) {
        if (requestId == null || requestId.isBlank() || requestId.length() > 80) {
            throw new IllegalArgumentException("요청 번호가 올바르지 않습니다.");
        }
        InkExchange pack = InkExchange.findById(packId)
                .orElseThrow(() -> new IllegalArgumentException("알 수 없는 묶음입니다."));

        PointWallet wallet = pointWalletRepository.findByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("지갑이 존재하지 않습니다."));

        String spendKey = EXCHANGE_KEY_PREFIX + requestId;
        PointTransaction existing = pointTransactionRepository.findByIdempotencyKey(spendKey).orElse(null);
        if (existing != null) {
            if (!existing.getUser().getId().equals(user.getId())) {
                throw new IllegalStateException("다른 유저의 요청입니다.");
            }
            return wallet;
        }

        wallet.useRedInk(pack.getRedCost());
        wallet.charge(pack.getPoints());

        pointTransactionRepository.save(PointTransaction.builder()
                .user(user)
                .idempotencyKey(spendKey)
                .type(TransactionType.USE)
                .amount(pack.getRedCost())
                .status(TransactionStatus.SUCCESS)
                .currency(PointTransaction.RED_INK)
                .build());
        pointTransactionRepository.save(PointTransaction.builder()
                .user(user)
                .idempotencyKey(spendKey + "-ink")
                .type(TransactionType.EARN)
                .amount(pack.getPoints())
                .status(TransactionStatus.SUCCESS)
                .build());
        return wallet;
    }

    @Transactional
    public void payInk(User user, int amount, String idempotencyKey) {
        if (getWallet(user).getBalance() < amount) throw new IllegalStateException("잉크가 모자라요.");
        usePoint(user, amount, idempotencyKey);
    }

    @Transactional
    public PointTransaction usePoint(User user, int amount, String idempotencyKey) {
        String redisKey = IDEMPOTENCY_KEY_PREFIX + idempotencyKey;
        Boolean isNew = redisTemplate.opsForValue()
                .setIfAbsent(redisKey, "processing", IDEMPOTENCY_TTL, TimeUnit.SECONDS);

        if (Boolean.FALSE.equals(isNew)) {
            throw new IllegalStateException("이미 처리된 요청입니다.");
        }

        if (pointTransactionRepository.findByIdempotencyKey(idempotencyKey).isPresent()) {
            redisTemplate.delete(redisKey);
            throw new IllegalStateException("이미 처리된 요청입니다.");
        }

        return debit(user, amount, idempotencyKey);
    }

    public boolean isRecorded(String idempotencyKey) {
        return pointTransactionRepository.findByIdempotencyKey(idempotencyKey).isPresent();
    }

    @Transactional
    public boolean useOnce(User user, int amount, String idempotencyKey) {
        if (isRecorded(idempotencyKey)) return false;
        debit(user, amount, idempotencyKey);
        return true;
    }

    private PointTransaction debit(User user, int amount, String idempotencyKey) {
        PointWallet wallet = pointWalletRepository.findByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("지갑이 존재하지 않습니다."));
        wallet.use(amount);

        PointTransaction transaction = PointTransaction.builder()
                .user(user)
                .idempotencyKey(idempotencyKey)
                .type(TransactionType.USE)
                .amount(amount)
                .status(TransactionStatus.SUCCESS)
                .build();

        return pointTransactionRepository.save(transaction);
    }

    @Transactional
    public PointWallet getWallet(User user) {
        return pointWalletRepository.findByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("지갑이 존재하지 않습니다."));
    }

}
