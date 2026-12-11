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
    /** 인앱결제 지급 내역의 키 앞머리 (point_transaction.idempotency_key = 이것 + 주문 번호). 환불 처리 화면이 이 키로 주문을 찾는다 */
    public static final String IAP_KEY_PREFIX = "iap-";
    private static final String EXCHANGE_KEY_PREFIX = "exchange-";
    /** 붉은 잉크를 쓴 내역의 키 앞머리 (point_transaction.idempotency_key = 이것 + useRedInk 의 key). 스티커 봉지 기록이 같은 키를 남긴다 */
    public static final String RED_USE_KEY_PREFIX = "reduse-";
    private static final long IDEMPOTENCY_TTL = 24 * 60 * 60; // 24시간

    // 광고 보상은 잉크 결제를 대신할 만큼 쉽게 쌓이면 안 되므로 설정(point.ad-reward.*)으로 조절한다
    @Value("${point.ad-reward.amount:200}")
    private int adRewardAmount = 200;
    @Value("${point.ad-reward.daily-limit:10}")
    private int adDailyLimit = 10;                 // 하루(KST) 받을 수 있는 횟수
    @Value("${point.ad-reward.cooldown-seconds:300}")
    private long adCooldownSeconds = 300;         // 한 번 받은 뒤 다음 보상까지
    @Value("${point.ad-reward.min-watch-ms:0}")
    private long adMinWatchMs = 0;                // 0이면 끔. 앱이 알려 준 시청 시간이 이보다 짧으면 지급하지 않는다
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final String AD_COOLDOWN_KEY_PREFIX = "point:ad-cooldown:";
    private static final String AD_DAILY_COUNT_KEY_PREFIX = "point:ad-count:";

    @Transactional
    public PointTransaction earnPoint(User user, int amount, String idempotencyKey) {
        return earn(user, amount, idempotencyKey, false);
    }

    /** 잉크를 지급하고 내역을 남긴다. redInk 이면 붉은 잉크, 아니면 검은 잉크 */
    private PointTransaction earn(User user, int amount, String idempotencyKey, boolean redInk) {

        // 1. Redis로 중복 요청 체크 (빠른 1차 필터)
        String redisKey = IDEMPOTENCY_KEY_PREFIX + idempotencyKey;
        Boolean isNew = redisTemplate.opsForValue()
                .setIfAbsent(redisKey, "processing", IDEMPOTENCY_TTL, TimeUnit.SECONDS);

        if (Boolean.FALSE.equals(isNew)) {
            throw new IllegalStateException("이미 처리된 요청입니다.");
        }

        // 2. DB로 중복 요청 체크 (정확한 2차 필터)
        if (pointTransactionRepository.findByIdempotencyKey(idempotencyKey).isPresent()) {
            redisTemplate.delete(redisKey);
            throw new IllegalStateException("이미 처리된 요청입니다.");
        }

        return credit(user, amount, idempotencyKey, redInk);
    }

    /**
     * 서버가 정한 지급을 키 하나에 한 번만 (예: 대회 우승 보상). 이미 그 키로 준 내역이 있으면 아무것도 하지 않고 false.
     * earn 과 같은 지갑 · 내역 길을 쓰되 Redis 1차 필터는 거치지 않는다: 부른 쪽의 트랜잭션이 되돌려지면 같은 키로 다시 줄 수 있어야 해서다
     * (키는 내역 표에서 유일하므로 두 번 들어가지 않는다). 지갑이 없으면 IllegalStateException.
     */
    @Transactional
    public boolean earnOnce(User user, int amount, String idempotencyKey, boolean redInk) {
        if (pointTransactionRepository.findByIdempotencyKey(idempotencyKey).isPresent()) return false;
        credit(user, amount, idempotencyKey, redInk);
        return true;
    }

    /** 지갑에 더하고 내역을 남긴다 (중복 확인은 부르는 쪽이 했다) */
    private PointTransaction credit(User user, int amount, String idempotencyKey, boolean redInk) {
        // 3. 포인트 지갑 잔액 증가 (낙관적 락으로 동시성 제어)
        PointWallet wallet = pointWalletRepository.findByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("지갑이 존재하지 않습니다."));
        if (redInk) wallet.chargeRedInk(amount);
        else wallet.charge(amount);

        // 4. 트랜잭션 기록 생성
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


    /**
     * 광고 시청 보상. 금액은 서버가 고정하고(클라이언트 값은 신뢰하지 않음),
     * 일정 시간에 한 번·하루 횟수로 제한해 광고를 연달아 보고 잉크를 대량으로 쌓는 것을 막는다.
     * watchMs: 앱이 잰 광고 시청 시간(모르면 null). 실제 분포를 로그로 보고, 필요하면 min-watch-ms 로 최소 시간을 건다.
     */
    @Transactional
    public PointTransaction earnAdReward(User user, String idempotencyKey, Long watchMs) {
        log.info("광고 보상 요청 - userId: {}, watchMs: {}", user.getId(), watchMs);
        AdBlock block = takeAdSlot(user, watchMs);
        if (block != null) {
            throw new IllegalStateException(block.message());
        }

        return earnPoint(user, adRewardAmount, idempotencyKey);
    }

    /** 광고 보상을 막은 이유. code 는 잉크 주머니의 광고 정산이 앱에 돌려주는 값 (CodedException) */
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

    /**
     * 광고 보상 한 번 몫을 잡는다: 최소 시청 시간을 보고, 대기 시간을 시작하고, 오늘 횟수를 하나 올린다.
     * 혼자 보는 광고 보상(earnAdReward)과 잉크 주머니의 광고 정산(InkPouchService)이 같은 대기 시간 · 하루 횟수를 나눠 쓴다.
     * 잡으면 null, 못 잡으면 이유 (대기 시간은 남기지 않는다)
     */
    AdBlock takeAdSlot(User user, Long watchMs) {
        if (adMinWatchMs > 0 && watchMs != null && watchMs < adMinWatchMs) {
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
            redisTemplate.delete(cooldownKey); // 못 받았으니 기다리게 하지 않는다
            return AdBlock.DAILY_LIMIT;
        }
        return null;
    }

    private String adCountKey(User user) {
        return AD_DAILY_COUNT_KEY_PREFIX + user.getId() + ":" + LocalDate.now(KST);
    }

    /** 앱이 광고를 보여 주기 전에 지금 받을 수 있는지 묻는다. 광고를 다 보고도 못 받는 일이 없게 한다 */
    public AdRewardStatus adRewardStatus(User user) {
        Long ttl = redisTemplate.getExpire(AD_COOLDOWN_KEY_PREFIX + user.getId(), TimeUnit.SECONDS);
        int nextInSeconds = ttl != null && ttl > 0 ? ttl.intValue() : 0;
        String used = redisTemplate.opsForValue().get(adCountKey(user));
        int usedToday = 0;
        try {
            usedToday = used == null ? 0 : Integer.parseInt(used);
        } catch (NumberFormatException ignored) {
            // 숫자가 아니면 0으로 본다
        }
        return new AdRewardStatus(adRewardAmount, adDailyLimit, Math.max(0, adDailyLimit - usedToday), nextInSeconds);
    }

    public record AdRewardStatus(int amount, int dailyLimit, int remainingToday, int nextInSeconds) {
    }

    /**
     * 인앱결제 지급. 얼마나 줄지는 서버가 SKU로 정하고, 토스 서버에 주문을 확인한 뒤에만 지급한다.
     * 같은 orderId를 다시 보내면(앱 재시작 후 미지급 주문 복구 등) 중복 지급 없이 기존 내역을 돌려준다.
     * knowsRedInk: 붉은 잉크를 아는 앱의 주문이면 붉은 잉크를, 예전 앱의 주문이면 그 앱 화면이 약속한 검은 잉크를 준다.
     */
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

    /**
     * 붉은 잉크를 쓴다(알 깨우기 등). 같은 key 가 이미 있으면 또 받지 않는다. 모자라면 IllegalStateException
     */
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

    /**
     * 붉은 잉크로 검은 잉크를 바꾼다. 드는 양과 받는 양은 서버가 묶음 표({@link InkExchange})로 정한다.
     * 같은 requestId가 다시 오면(응답을 못 받고 다시 보낸 경우) 또 바꾸지 않고 지금 지갑을 돌려준다.
     */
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

        // 지갑의 낙관적 락(@Version)과 내역의 고유 키가 같은 요청이 동시에 두 번 처리되는 것을 막는다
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
    public PointTransaction usePoint(User user, int amount, String idempotencyKey) {

        // 1. Redis 중복 체크
        String redisKey = IDEMPOTENCY_KEY_PREFIX + idempotencyKey;
        Boolean isNew = redisTemplate.opsForValue()
                .setIfAbsent(redisKey, "processing", IDEMPOTENCY_TTL, TimeUnit.SECONDS);

        if (Boolean.FALSE.equals(isNew)) {
            throw new IllegalStateException("이미 처리된 요청입니다.");
        }

        // 2. DB 중복 체크
        if (pointTransactionRepository.findByIdempotencyKey(idempotencyKey).isPresent()) {
            redisTemplate.delete(redisKey);
            throw new IllegalStateException("이미 처리된 요청입니다.");
        }

        // 3. 포인트 차감 (잔액 부족시 예외 발생)
        PointWallet wallet = pointWalletRepository.findByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("지갑이 존재하지 않습니다."));
        wallet.use(amount);

        // 4. 트랜잭션 기록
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
