package com.tamagochi.tamagochi.service.point;

import com.tamagochi.tamagochi.domain.economy.EconomyRules;
import com.tamagochi.tamagochi.domain.point.PointTransaction;
import com.tamagochi.tamagochi.domain.point.PointWallet;
import com.tamagochi.tamagochi.domain.point.TransactionStatus;
import com.tamagochi.tamagochi.domain.point.TransactionType;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.point.PointTransactionRepository;
import com.tamagochi.tamagochi.repository.point.PointWalletRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * 잉크 주머니 (2026-12-12). 광장 사냥의 검은 잉크는 지갑에 바로 들어가지 않고 주머니(point_wallet.hunt_pouch)에 쌓인다.
 * 주머니에는 상한(economy.hunt.pouch-cap)이 있어, 가득 차면 홈에 와서 정산해야 다시 쌓인다:
 * 그대로 받거나(1배), 광고를 보고 받는다(pouch-ad-multiplier 배). 광고 정산은 광고 보상 한 번으로 쳐서
 * 혼자 보는 광고 보상(PointService.earnAdReward)과 같은 하루 횟수 · 대기 시간 · 최소 시청 시간을 나눠 쓴다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InkPouchService {

    /** 정산 내역의 키 앞머리 (point_transaction.idempotency_key = 이것 + 앱의 requestId). 같은 requestId 는 한 번만 받는다 */
    public static final String SETTLE_KEY_PREFIX = "pouch-";
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final PointWalletRepository pointWalletRepository;
    private final PointTransactionRepository pointTransactionRepository;
    private final PointService pointService;
    private final EconomyRules rules;

    /** 사냥 한 마리가 주머니에 넣은 결과. added: 이번에 들어간 양 (가득 차 있으면 0) */
    public record Fill(int added, int amount, int cap, boolean full) {}

    /**
     * 주머니 상태. adRemaining: 오늘 남은 광고 보상 횟수(혼자 보는 광고와 함께 센다).
     * adNextAt: 광고 정산을 다시 할 수 있는 시각(epoch ms). 지금 되면 0, 오늘 횟수를 다 쓰면 내일 0시(KST).
     * adNextInSeconds: 같은 것을 지금부터 몇 초 뒤로 (폰 시계가 틀려도 쓸 수 있게)
     */
    public record PouchView(int amount, int cap, boolean full, int adMultiplier, int adRemaining, long adNextAt, long adNextInSeconds) {}

    /** 정산 결과. settled: 지갑에 들어간 검은 잉크, balance: 정산 뒤 검은 잉크 잔액 */
    public record SettleResult(int settled, int balance, PouchView pouch) {}

    /**
     * 사냥 한 마리 몫을 주머니에 넣는다 (부르는 쪽의 트랜잭션 안에서). amount 는 화가 2배까지 붙은 양이고 상한을 넘는 만큼은 버린다.
     * 지갑이 없으면 IllegalStateException (예전에 사냥 잉크를 바로 줄 때와 같다)
     */
    @Transactional
    public Fill fill(long userId, int amount) {
        PointWallet wallet = pointWalletRepository.findByUserId(userId)
                .orElseThrow(() -> new IllegalStateException("지갑이 존재하지 않습니다."));
        int cap = rules.huntPouchCap();
        int added = wallet.addToPouch(amount, cap);
        return new Fill(added, wallet.pouchAmount(), cap, wallet.pouchAmount() >= cap);
    }

    @Transactional(readOnly = true)
    public PouchView view(User user) {
        return view(user, wallet(user));
    }

    /**
     * 주머니를 정산한다. withAd 면 광고 보상 한 번을 쓰고 pouch-ad-multiplier 배를 받는다.
     * 같은 requestId 가 다시 오면(응답을 못 받고 다시 보낸 경우) 또 주지 않고 처음에 받은 양과 지금 상태를 돌려준다.
     * 주머니가 비었으면 POUCH_EMPTY, 광고 정산이 막히면(하루 횟수 · 대기 시간 · 시청 시간) AD_* 코드로 거절하고 주머니는 그대로 둔다
     * (앱은 그대로 받기로 넘어갈 수 있다).
     */
    @Transactional
    public SettleResult settle(User user, boolean withAd, String requestId, Long watchMs) {
        if (requestId == null || requestId.isBlank() || requestId.length() > 80) {
            throw new IllegalArgumentException("요청 번호가 올바르지 않습니다.");
        }
        PointWallet wallet = wallet(user);

        String key = SETTLE_KEY_PREFIX + requestId;
        PointTransaction existing = pointTransactionRepository.findByIdempotencyKey(key).orElse(null);
        if (existing != null) {
            if (!existing.getUser().getId().equals(user.getId())) {
                throw new IllegalStateException("다른 유저의 요청입니다.");
            }
            return new SettleResult(existing.getAmount(), wallet.getBalance(), view(user, wallet));
        }

        int amount = wallet.pouchAmount();
        if (amount <= 0) {
            throw new CodedException("POUCH_EMPTY", "주머니에 잉크가 없어요.");
        }
        int settled = amount;
        if (withAd) {
            PointService.AdBlock block = pointService.takeAdSlot(user, watchMs);
            if (block != null) {
                throw new CodedException(block.code(), block.message());   // 주머니는 그대로 (트랜잭션 안에서 아무것도 바꾸지 않았다)
            }
            settled = amount * rules.huntPouchAdMultiplier();
        }

        // 지갑의 낙관적 락(@Version)과 내역의 고유 키가 같은 정산이 겹쳐 두 번 들어가는 것을 막는다
        wallet.emptyPouch();
        wallet.charge(settled);
        pointTransactionRepository.save(PointTransaction.builder()
                .user(user)
                .idempotencyKey(key)
                .type(TransactionType.EARN)   // 새 종류를 만들지 않는다: 운영 DB 의 type 열은 enum('EARN','USE') 라 ddl-auto=update 로는 값이 늘지 않는다
                .amount(settled)
                .status(TransactionStatus.SUCCESS)
                .build());
        log.info("잉크 주머니 정산 - userId: {}, pouch: {}, withAd: {}, settled: {}", user.getId(), amount, withAd, settled);
        return new SettleResult(settled, wallet.getBalance(), view(user, wallet));
    }

    private PointWallet wallet(User user) {
        return pointWalletRepository.findByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("지갑이 존재하지 않습니다."));
    }

    private PouchView view(User user, PointWallet wallet) {
        int cap = rules.huntPouchCap();
        int amount = wallet.pouchAmount();
        PointService.AdRewardStatus ad = pointService.adRewardStatus(user);
        Instant now = Instant.now();
        long nextAt;
        if (ad.remainingToday() <= 0) {
            nextAt = LocalDate.now(KST).plusDays(1).atStartOfDay(KST).toInstant().toEpochMilli();
        } else if (ad.nextInSeconds() > 0) {
            nextAt = now.toEpochMilli() + ad.nextInSeconds() * 1000L;
        } else {
            nextAt = 0;
        }
        long nextIn = nextAt == 0 ? 0 : Math.max(0, (nextAt - now.toEpochMilli() + 999) / 1000);
        return new PouchView(amount, cap, amount >= cap, rules.huntPouchAdMultiplier(), ad.remainingToday(), nextAt, nextIn);
    }
}
