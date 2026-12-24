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

@Slf4j
@Service
@RequiredArgsConstructor
public class InkPouchService {
    public static final String SETTLE_KEY_PREFIX = "pouch-";
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final PointWalletRepository pointWalletRepository;
    private final PointTransactionRepository pointTransactionRepository;
    private final PointService pointService;
    private final EconomyRules rules;

    public record Fill(int added, int amount, int cap, boolean full) {}

    public record PouchView(int amount, int cap, boolean full, int adMultiplier, int adRemaining, long adNextAt, long adNextInSeconds) {}

    public record SettleResult(int settled, int balance, PouchView pouch) {}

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
                throw new CodedException(block.code(), block.message());
            }
            settled = amount * rules.huntPouchAdMultiplier();
        }

        wallet.emptyPouch();
        wallet.charge(settled);
        pointTransactionRepository.save(PointTransaction.builder()
                .user(user)
                .idempotencyKey(key)
                .type(TransactionType.EARN)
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
