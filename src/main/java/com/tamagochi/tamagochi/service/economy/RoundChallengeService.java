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

    public record Progressed(int earned, int granted, int runGranted, int todayInk, int dailyCap, int ink) {}

    public record Resumed(String runId, int rounds, int runGranted, int todayInk, int dailyCap) {}

    public record Finished(int earned, int granted, int runEarned, int runGranted, int todayInk, int dailyCap, int ink) {}

    private record Paid(int earned, int granted, int todayInk) {}

    public Started start(User user) {
        LocalDateTime now = LocalDateTime.now(clock);
        RoundChallengeRun run = runs.save(new RoundChallengeRun(UUID.randomUUID().toString(), user.getId(), now));
        return new Started(run.getId(), todayInk(user, now.toLocalDate()), rules.dailyCap());
    }

    public Progressed progress(User user, String runId, Integer rounds) {
        requireInput(runId, rounds);
        return retry.run(() -> record(user, runId, rounds));
    }

    public Resumed resume(User user, String runId) {
        if (runId == null || runId.isBlank()) throw runNotFound();
        RoundChallengeRun run = runs.findByIdAndUserId(runId, user.getId()).orElseThrow(RoundChallengeService::runNotFound);
        LocalDateTime now = LocalDateTime.now(clock);
        requireOpen(run, now);
        return new Resumed(run.getId(), run.clearedRounds(), run.grantedInk(), todayInk(user, now.toLocalDate()), rules.dailyCap());
    }

    public Finished finish(User user, String runId, Integer rounds) {
        requireInput(runId, rounds);
        return retry.run(() -> settle(user, runId, rounds));
    }

    private Progressed record(User user, String runId, int rounds) {
        RoundChallengeRun run = runs.lockMine(runId, user.getId()).orElseThrow(RoundChallengeService::runNotFound);
        LocalDateTime now = LocalDateTime.now(clock);
        requireOpen(run, now);
        if (rounds <= run.clearedRounds()) return progressed(user, run, new Paid(0, 0, todayInk(user, now.toLocalDate())));

        requireNotTooFast(run, rounds, now);
        Paid paid = pay(user, run, rules.roundInk(rounds) - run.earnedInk(), "-" + rounds, now);
        run.progress(rounds, paid.earned(), paid.granted(), now);
        log.info("라운드 도전 기록 - user: {}, run: {}, rounds: {}, earned: {}, granted: {}, today: {}",
                user.getId(), run.getId(), rounds, paid.earned(), paid.granted(), paid.todayInk());
        return progressed(user, run, paid);
    }

    private Finished settle(User user, String runId, int rounds) {
        RoundChallengeRun run = runs.lockMine(runId, user.getId()).orElseThrow(RoundChallengeService::runNotFound);
        LocalDateTime now = LocalDateTime.now(clock);
        if (run.finished()) return finished(user, run, todayInk(user, now.toLocalDate()));

        requireOpen(run, now);
        int cleared = Math.max(rounds, run.clearedRounds());
        requireNotTooFast(run, cleared, now);
        Paid paid = pay(user, run, rules.ink(cleared) - run.earnedInk(), "", now);
        run.finish(cleared, paid.earned(), paid.granted(), now);
        log.info("라운드 도전 끝 - user: {}, run: {}, rounds: {}, seconds: {}, earned: {}, granted: {}, runGranted: {}, today: {}",
                user.getId(), run.getId(), cleared, Duration.between(run.getStartedAt(), now).toSeconds(),
                paid.earned(), paid.granted(), run.grantedInk(), paid.todayInk());
        return finished(user, run, paid.todayInk());
    }

    private Paid pay(User user, RoundChallengeRun run, int earned, String keySuffix, LocalDateTime now) {
        LocalDate day = now.toLocalDate();
        dailyPlays.open(user.getId(), day, now);
        dailyPlays.lock(user.getId(), day);
        int before = todayInk(user, day);
        int granted = rules.grant(earned, before);
        if (granted > 0) pointService.earnOnce(user, granted, KEY_PREFIX + run.getId() + keySuffix, false);
        return new Paid(earned, granted, before + granted);
    }

    private void requireInput(String runId, Integer rounds) {
        if (!rules.validRounds(rounds)) throw new CodedException("BAD_ROUNDS", "깬 라운드 수가 올바르지 않아요.");
        if (runId == null || runId.isBlank()) throw runNotFound();
    }

    private void requireOpen(RoundChallengeRun run, LocalDateTime now) {
        if (run.finished()) throw new CodedException("RUN_FINISHED", "이미 끝난 판이에요.");
        if (run.sinceActive(now).compareTo(rules.maxElapsed()) > 0) {
            throw new CodedException("RUN_EXPIRED", "시간이 너무 지난 판이에요. 새로 시작해 주세요.");
        }
    }

    private void requireNotTooFast(RoundChallengeRun run, int cleared, LocalDateTime now) {
        if (run.sinceActive(now).compareTo(rules.minElapsed(cleared - run.clearedRounds())) < 0) {
            throw new CodedException("TOO_FAST", "아직 끝날 수 없는 판이에요.");
        }
    }

    private Progressed progressed(User user, RoundChallengeRun run, Paid paid) {
        return new Progressed(paid.earned(), paid.granted(), run.grantedInk(), paid.todayInk(), rules.dailyCap(), balance(user));
    }

    private Finished finished(User user, RoundChallengeRun run, int todayInk) {
        return new Finished(run.finishEarnedInk(), run.finishGrantedInk(), run.earnedInk(), run.grantedInk(), todayInk, rules.dailyCap(), balance(user));
    }

    private int balance(User user) {
        return pointService.getWallet(user).getBalance();
    }

    private int todayInk(User user, LocalDate day) {
        return Math.toIntExact(runs.grantedOn(user.getId(), day));
    }

    private static CodedException runNotFound() {
        return new CodedException("RUN_NOT_FOUND", "판을 찾을 수 없어요.");
    }
}
