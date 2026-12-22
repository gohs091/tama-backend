package com.tamagochi.tamagochi.service.point;

import com.tamagochi.tamagochi.domain.point.PointWallet;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.point.PointWalletRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

@Service
@RequiredArgsConstructor
public class VisitRewardService {

    public static final int AMOUNT = 100;
    public static final Duration INTERVAL = Duration.ofHours(4);

    private final PointWalletRepository pointWalletRepository;
    private final PointService pointService;
    private final Clock clock;
    private final com.tamagochi.tamagochi.service.membership.PainterMembershipService membershipService;

    public record Status(boolean granted, int amount, int balance, long nextInSeconds) {}

    public record Peek(int amount, long nextInSeconds) {}

    public Peek peek(User user) {
        PointWallet wallet = pointWalletRepository.findByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("지갑이 존재하지 않습니다."));
        int amount = membershipService.isPainter(user.getId()) ? AMOUNT * 2 : AMOUNT;
        Instant last = wallet.getVisitRewardAt();
        if (last == null) return new Peek(amount, 0);
        Duration since = Duration.between(last, clock.instant());
        return new Peek(amount, since.compareTo(INTERVAL) < 0 ? INTERVAL.minus(since).toSeconds() : 0);
    }

    @Transactional
    public Status claim(User user) {
        PointWallet wallet = pointWalletRepository.findByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("지갑이 존재하지 않습니다."));
        Instant now = clock.instant();
        Instant last = wallet.getVisitRewardAt();
        if (last != null) {
            Duration since = Duration.between(last, now);
            if (since.compareTo(INTERVAL) < 0) {
                return new Status(false, 0, wallet.getBalance(), INTERVAL.minus(since).toSeconds());
            }
        }
        String key = "visit-" + user.getId() + "-" + (last == null ? 0 : last.toEpochMilli());
        int amount = membershipService.isPainter(user.getId()) ? AMOUNT * 2 : AMOUNT;
        pointService.earnPoint(user, amount, key);
        wallet.markVisitReward(now);
        return new Status(true, amount, wallet.getBalance(), INTERVAL.toSeconds());
    }
}
