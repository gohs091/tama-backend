package com.tamagochi.tamagochi.service.economy;

import com.tamagochi.tamagochi.domain.economy.RoundChallengeRules;
import com.tamagochi.tamagochi.domain.economy.RoundChallengeRun;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.economy.DailyPlayRepository;
import com.tamagochi.tamagochi.repository.economy.RoundChallengeRunRepository;
import com.tamagochi.tamagochi.service.common.OptimisticRetry;
import com.tamagochi.tamagochi.service.point.PointService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class RoundChallengeService {

    private static final String KEY_PREFIX = "round-challenge-";

    private final RoundChallengeRunRepository runs;
    private final DailyPlayRepository dailyPlays;
    private final PointService pointService;
    private final RoundChallengeRules rules;
    private final OptimisticRetry retry;
    private final Clock clock;

    public record Started(String runId, int todayInk, int dailyCap) {}

    public record Finished(int earned, int granted, int todayInk, int dailyCap, int ink) {}

    public Started start(User user) {
        LocalDateTime now = LocalDateTime.now(clock);
        RoundChallengeRun run = runs.save(new RoundChallengeRun(UUID.randomUUID().toString(), user.getId(), now));
        return new Started(run.getId(), todayInk(user, now.toLocalDate()), rules.dailyCap());
    }

    public Finished finish(User user, String runId, Integer rounds) {
        if (!rules.validRounds(rounds)) throw new CodedException("BAD_ROUNDS", "깬 라운드 수가 올바르지 않아요.");
        if (runId == null || runId.isBlank()) throw runNotFound();
        return retry.run(() -> settle(user, runId, rounds));
    }

    private Finished settle(User user, String runId, int rounds) {
        RoundChallengeRun run = runs.lockMine(runId, user.getId()).orElseThrow(RoundChallengeService::runNotFound);
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate day = now.toLocalDate();
        if (run.finished()) return finished(user, run, todayInk(user, day));

        Duration elapsed = run.elapsed(now);
        if (elapsed.compareTo(rules.maxElapsed()) > 0) throw new CodedException("RUN_EXPIRED", "시간이 너무 지난 판이에요. 새로 시작해 주세요.");
        if (elapsed.compareTo(rules.minElapsed(rounds)) < 0) throw new CodedException("TOO_FAST", "아직 끝날 수 없는 판이에요.");

        dailyPlays.open(user.getId(), day, now);
        dailyPlays.lock(user.getId(), day);
        int before = todayInk(user, day);
        int earned = rules.ink(rounds);
        int granted = rules.grant(earned, before);
        run.finish(rounds, earned, granted, now);
        if (granted > 0) pointService.earnOnce(user, granted, KEY_PREFIX + run.getId(), false);
        log.info("라운드 도전 끝 - user: {}, run: {}, rounds: {}, seconds: {}, earned: {}, granted: {}, today: {}",
                user.getId(), run.getId(), rounds, elapsed.toSeconds(), earned, granted, before + granted);
        return finished(user, run, before + granted);
    }

    private Finished finished(User user, RoundChallengeRun run, int todayInk) {
        return new Finished(run.getEarned(), run.getGranted(), todayInk, rules.dailyCap(), pointService.getWallet(user).getBalance());
    }

    private int todayInk(User user, LocalDate day) {
        return Math.toIntExact(runs.grantedOn(user.getId(), day));
    }

    private static CodedException runNotFound() {
        return new CodedException("RUN_NOT_FOUND", "판을 찾을 수 없어요.");
    }
}
