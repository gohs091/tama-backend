package com.tamagochi.tamagochi.service.point;

import com.tamagochi.tamagochi.domain.point.PointWallet;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.point.PointWalletRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;

@Service
@RequiredArgsConstructor
public class InkBathService {

    public static final int MAX_MINUTES = 4 * 60;
    public static final int INK_PER_HOUR = 30;

    private final PointWalletRepository pointWalletRepository;
    private final PointService pointService;
    private final TamagotchiRepository tamagotchiRepository;
    private final Clock clock;

    public record Status(boolean running, boolean canStart, int elapsedMinutes, int remainingMinutes,
                         int accruedInk, int maxMinutes, int inkPerHour, int paidInk, int balance) {}

    @Transactional
    public Status status(User user) {
        PointWallet wallet = wallet(user);
        int paid = 0;
        if (wallet.bathRunning() && (finished(wallet) || !today().equals(wallet.getBathDate()))) {
            paid = settle(user, wallet);
        }
        return build(wallet, paid);
    }

    @Transactional
    public Status start(User user) {
        PointWallet wallet = wallet(user);
        if (wallet.bathRunning() && (finished(wallet) || !today().equals(wallet.getBathDate()))) {
            settle(user, wallet);
        }
        if (wallet.bathRunning()) {
            throw new IllegalStateException("이미 잉크통에 들어가 있어요.");
        }
        LocalDate today = today();
        if (today.equals(wallet.getBathDate())) {
            throw new IllegalStateException("잉크통 충전은 하루에 한 번만 할 수 있어요.");
        }
        Tamagotchi pet = tamagotchiRepository.findActiveByUserId(user.getId()).orElse(null);
        if (pet != null) {
            if (pet.isDead()) throw new IllegalStateException("끄적이가 죽어서 잉크통에 들어갈 수 없어요.");
            if (pet.isSleeping()) throw new IllegalStateException("자고 있을 땐 잉크통에 들어갈 수 없어요.");
            if (pet.isAdventuring()) throw new IllegalStateException("모험 중에는 잉크통에 들어갈 수 없어요.");
            pet.setBathing(true);
        }
        wallet.startBath(today, clock.instant());
        return build(wallet, 0);
    }

    @Transactional
    public Status stop(User user) {
        PointWallet wallet = wallet(user);
        int paid = wallet.bathRunning() ? settle(user, wallet) : 0;
        return build(wallet, paid);
    }

    static int inkFor(long minutes) {
        long capped = Math.min(Math.max(minutes, 0), MAX_MINUTES);
        return (int) (capped * INK_PER_HOUR / 60);
    }

    private int settle(User user, PointWallet wallet) {
        int ink = inkFor(elapsedMinutes(wallet));
        String key = "ink-bath-" + user.getId() + "-" + wallet.getBathStartedAt().toEpochMilli();
        if (ink > 0) pointService.earnPoint(user, ink, key);
        wallet.settleBath();
        tamagotchiRepository.findActiveByUserId(user.getId()).ifPresent(p -> p.setBathing(false));
        return ink;
    }

    private Status build(PointWallet wallet, int paidInk) {
        boolean running = wallet.bathRunning();
        long elapsed = running ? Math.min(elapsedMinutes(wallet), MAX_MINUTES) : 0;
        boolean canStart = !running && !today().equals(wallet.getBathDate());
        return new Status(running, canStart, (int) elapsed, running ? (int) (MAX_MINUTES - elapsed) : 0,
                running ? inkFor(elapsed) : 0, MAX_MINUTES, INK_PER_HOUR, paidInk, wallet.getBalance());
    }

    private boolean finished(PointWallet wallet) {
        return elapsedMinutes(wallet) >= MAX_MINUTES;
    }

    private long elapsedMinutes(PointWallet wallet) {
        return Duration.between(wallet.getBathStartedAt(), Instant.now(clock)).toMinutes();
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private PointWallet wallet(User user) {
        return pointWalletRepository.findByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("지갑이 존재하지 않습니다."));
    }
}
