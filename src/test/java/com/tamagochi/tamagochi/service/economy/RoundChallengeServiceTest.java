package com.tamagochi.tamagochi.service.economy;

import com.tamagochi.tamagochi.domain.economy.RoundChallengeRules;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.economy.RoundChallengeRunRepository;
import com.tamagochi.tamagochi.repository.point.PointTransactionRepository;
import com.tamagochi.tamagochi.repository.point.PointWalletRepository;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
import com.tamagochi.tamagochi.service.economy.RoundChallengeService.AdBonus;
import com.tamagochi.tamagochi.service.economy.RoundChallengeService.Finished;
import com.tamagochi.tamagochi.service.economy.RoundChallengeService.Progressed;
import com.tamagochi.tamagochi.service.economy.RoundChallengeService.Resumed;
import com.tamagochi.tamagochi.service.economy.RoundChallengeService.Started;
import com.tamagochi.tamagochi.service.point.PointService;
import com.tamagochi.tamagochi.service.user.UserService;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@Import(EconomyTestClock.Config.class)
class RoundChallengeServiceTest {

    @MockitoBean StringRedisTemplate redisTemplate;

    @Autowired RoundChallengeService service;
    @Autowired RoundChallengeRules rules;
    @Autowired PointService pointService;
    @Autowired RoundChallengeRunRepository runs;
    @Autowired PointWalletRepository wallets;
    @Autowired PointTransactionRepository transactions;
    @Autowired UserService userService;
    @Autowired AuthTokenService tokens;
    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate jdbc;
    @Autowired EconomyTestClock clock;

    private User user;
    private int base;

    @BeforeEach
    void setUp() {
        clock.setKst("2026-12-24T12:00:00");
        user = userService.createUser("toss_round_" + System.nanoTime(), "도전");
        base = ink();
    }

    private int ink() {
        return wallets.findByUserId(user.getId()).orElseThrow().getBalance();
    }

    private long minSeconds(int rounds) {
        return rules.minElapsed(rounds).toSeconds();
    }

    private Finished play(int rounds) {
        String runId = service.start(user).runId();
        clock.plusSeconds(minSeconds(rounds));
        return service.finish(user, runId, rounds, false);
    }

    private Finished closed(int earned, int granted, int runEarned, int runGranted, int todayInk, int ink) {
        return new Finished(earned, granted, runEarned, runGranted, todayInk, 1000, ink, runEarned == 0 ? 0 : Math.max(200, runEarned), 5);
    }

    private String finishedRun(int rounds) {
        String runId = service.start(user).runId();
        clock.plusSeconds(minSeconds(rounds));
        service.finish(user, runId, rounds, false);
        return runId;
    }

    private static void refused(String code, ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(CodedException.class, e -> assertThat(e.getCode()).isEqualTo(code));
    }

    @Test
    void 깬_라운드만큼_잉크를_주고_기록을_남긴다() {
        assertThat(play(0)).isEqualTo(closed(0, 0, 0, 0, 0, base));
        assertThat(play(1)).isEqualTo(closed(5, 5, 5, 5, 5, base + 5));
        assertThat(play(24)).isEqualTo(closed(396, 396, 396, 396, 401, base + 401));
        Started next = service.start(user);
        assertThat(next.todayInk()).isEqualTo(401);
        assertThat(next.dailyCap()).isEqualTo(1000);
        clock.plusSeconds(minSeconds(25));
        assertThat(service.finish(user, next.runId(), 25, false)).isEqualTo(closed(525, 525, 525, 525, 926, base + 926));
        assertThat(ink()).isEqualTo(base + 926);
        assertThat(transactions.findByIdempotencyKey("round-challenge-" + next.runId()).orElseThrow().getAmount()).isEqualTo(525);
    }

    @Test
    void 하루_상한에서_잘리고_그_뒤로는_0을_주며_날이_바뀌면_다시_센다() {
        assertThat(play(25).granted()).isEqualTo(525);
        assertThat(play(25)).isEqualTo(closed(525, 475, 525, 475, 1000, base + 1000));
        assertThat(play(25)).isEqualTo(closed(525, 0, 525, 0, 1000, base + 1000));
        assertThat(service.start(user).todayInk()).isEqualTo(1000);

        clock.setKst("2026-12-24T23:58:00");
        String overnight = service.start(user).runId();
        clock.setKst("2026-12-25T00:03:00");
        assertThat(service.start(user).todayInk()).isZero();
        assertThat(service.finish(user, overnight, 25, false)).isEqualTo(closed(525, 525, 525, 525, 525, base + 1525));
    }

    @Test
    void 끝난_판을_다시_보내면_같은_응답을_주고_잉크는_한_번만_준다() {
        String runId = service.start(user).runId();
        clock.plusSeconds(minSeconds(25));
        Finished first = service.finish(user, runId, 25, false);
        assertThat(service.finish(user, runId, 25, false)).isEqualTo(first);
        assertThat(service.finish(user, runId, 3, false)).isEqualTo(first);
        assertThat(ink()).isEqualTo(base + 525);
        clock.plusSeconds(7 * 3600);
        assertThat(service.finish(user, runId, 25, false)).isEqualTo(new Finished(525, 525, 525, 525, 525, 1000, base + 525, 0, 5));
    }

    @Test
    void 남의_판과_없는_판은_찾을_수_없다() {
        User other = userService.createUser("toss_round_other_" + System.nanoTime(), "남");
        String theirs = service.start(other).runId();
        clock.plusSeconds(minSeconds(25));
        refused("RUN_NOT_FOUND", () -> service.finish(user, theirs, 25, false));
        refused("RUN_NOT_FOUND", () -> service.finish(user, "nope", 25, false));
        refused("RUN_NOT_FOUND", () -> service.finish(user, null, 25, false));
        assertThat(runs.findById(theirs).orElseThrow().finished()).isFalse();
        assertThat(service.finish(other, theirs, 25, false).granted()).isEqualTo(525);
        assertThat(ink()).isEqualTo(base);
    }

    @Test
    void 범위_밖_라운드는_거절한다() {
        String runId = service.start(user).runId();
        clock.plusSeconds(3600);
        refused("BAD_ROUNDS", () -> service.finish(user, runId, -1, false));
        refused("BAD_ROUNDS", () -> service.finish(user, runId, 26, false));
        refused("BAD_ROUNDS", () -> service.finish(user, runId, null, false));
        assertThat(service.finish(user, runId, 25, false).granted()).isEqualTo(525);
    }

    @Test
    void 너무_빠르면_거절하고_시간이_차면_받는다() {
        String runId = service.start(user).runId();
        clock.plusSeconds(minSeconds(25) - 1);
        refused("TOO_FAST", () -> service.finish(user, runId, 25, false));
        assertThat(ink()).isEqualTo(base);
        clock.plusSeconds(1);
        assertThat(service.finish(user, runId, 25, false).granted()).isEqualTo(525);
    }

    @Test
    void 여섯_시간까지만_받는다() {
        String onTime = service.start(user).runId();
        String late = service.start(user).runId();
        clock.plusSeconds(6 * 3600);
        assertThat(service.finish(user, onTime, 1, false).granted()).isEqualTo(5);
        clock.plusSeconds(1);
        refused("RUN_EXPIRED", () -> service.finish(user, late, 1, false));
        assertThat(ink()).isEqualTo(base + 5);
    }

    @Test
    void 여러_판을_한꺼번에_끝내도_상한을_넘지_않는다() throws Exception {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 4; i++) ids.add(service.start(user).runId());
        clock.plusSeconds(minSeconds(25));
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(ids.size());
        try {
            List<Future<Finished>> all = new ArrayList<>();
            for (String id : ids) all.add(pool.submit(() -> {
                go.await();
                return service.finish(user, id, 25, false);
            }));
            go.countDown();
            int granted = 0;
            for (Future<Finished> f : all) granted += f.get().granted();
            assertThat(granted).isEqualTo(1000);
        } finally {
            pool.shutdownNow();
        }
        assertThat(ink()).isEqualTo(base + 1000);
    }

    private Progressed advance(String runId, int from, int to) {
        clock.plusSeconds(minSeconds(to - from));
        return service.progress(user, runId, to);
    }

    @Test
    void 도중_기록은_늘어난_라운드만큼만_바로_준다() {
        String runId = service.start(user).runId();
        assertThat(service.progress(user, runId, 0)).isEqualTo(new Progressed(0, 0, 0, 0, 1000, base));
        assertThat(advance(runId, 0, 1)).isEqualTo(new Progressed(5, 5, 5, 5, 1000, base + 5));
        assertThat(advance(runId, 1, 3)).isEqualTo(new Progressed(13, 13, 18, 18, 1000, base + 18));
        assertThat(service.progress(user, runId, 3)).isEqualTo(new Progressed(0, 0, 18, 18, 1000, base + 18));
        assertThat(service.progress(user, runId, 2)).isEqualTo(new Progressed(0, 0, 18, 18, 1000, base + 18));
        assertThat(ink()).isEqualTo(base + 18);
        assertThat(transactions.findByIdempotencyKey("round-challenge-" + runId + "-3").orElseThrow().getAmount()).isEqualTo(13);
    }

    @Test
    void 끝낼_때는_나머지와_덤만_준다() {
        String runId = service.start(user).runId();
        advance(runId, 0, 10);
        clock.plusSeconds(minSeconds(15));
        Finished first = service.finish(user, runId, 25, false);
        assertThat(first).isEqualTo(closed(430, 430, 525, 525, 525, base + 525));
        assertThat(service.finish(user, runId, 25, false)).isEqualTo(first);
        assertThat(ink()).isEqualTo(base + 525);
    }

    @Test
    void 스물다섯까지_기록했으면_끝낼_때_덤만_준다() {
        String runId = service.start(user).runId();
        assertThat(advance(runId, 0, 25).runGranted()).isEqualTo(425);
        assertThat(service.finish(user, runId, 25, false)).isEqualTo(closed(100, 100, 525, 525, 525, base + 525));
    }

    @Test
    void 기록보다_적은_라운드로_끝내도_준_잉크는_그대로다() {
        String runId = service.start(user).runId();
        advance(runId, 0, 10);
        assertThat(service.finish(user, runId, 8, false)).isEqualTo(closed(0, 0, 95, 95, 95, base + 95));
        assertThat(runs.findById(runId).orElseThrow().getRounds()).isEqualTo(10);
    }

    @Test
    void 도중_기록도_하루_상한에서_잘리고_잘린_몫은_나중에_주지_않는다() {
        clock.setKst("2026-12-24T23:00:00");
        play(25);
        assertThat(play(24).todayInk()).isEqualTo(921);
        String runId = service.start(user).runId();
        assertThat(advance(runId, 0, 10)).isEqualTo(new Progressed(95, 79, 79, 1000, 1000, base + 1000));
        assertThat(advance(runId, 10, 11)).isEqualTo(new Progressed(15, 0, 79, 1000, 1000, base + 1000));

        clock.setKst("2026-12-25T00:00:00");
        assertThat(service.resume(user, runId)).isEqualTo(new Resumed(runId, 11, 79, 0, 1000));
        assertThat(service.finish(user, runId, 12, false)).isEqualTo(closed(16, 16, 126, 95, 16, base + 1016));
    }

    @Test
    void 날이_바뀌면_주는_날의_몫으로_센다() {
        clock.setKst("2026-12-24T23:58:00");
        String runId = service.start(user).runId();
        assertThat(advance(runId, 0, 10).todayInk()).isEqualTo(95);
        clock.setKst("2026-12-25T00:01:00");
        assertThat(service.progress(user, runId, 11)).isEqualTo(new Progressed(15, 15, 110, 15, 1000, base + 110));
        assertThat(advance(runId, 11, 12)).isEqualTo(new Progressed(16, 16, 126, 31, 1000, base + 126));
        clock.plusSeconds(minSeconds(13));
        assertThat(service.finish(user, runId, 25, false)).isEqualTo(closed(399, 399, 525, 525, 430, base + 525));
        assertThat(service.start(user).todayInk()).isEqualTo(430);
    }

    @Test
    void 너무_빠른지는_직전_기록부터_늘어난_라운드로_본다() {
        String runId = service.start(user).runId();
        clock.plusSeconds(3600);
        service.progress(user, runId, 5);
        clock.plusSeconds(minSeconds(2) - 1);
        refused("TOO_FAST", () -> service.progress(user, runId, 7));
        refused("TOO_FAST", () -> service.finish(user, runId, 7, false));
        assertThat(ink()).isEqualTo(base + 35);
        clock.plusSeconds(1);
        assertThat(service.progress(user, runId, 7).granted()).isEqualTo(21);
    }

    @Test
    void 이어_하기는_기록을_돌려주기만_한다() {
        String runId = service.start(user).runId();
        assertThat(service.resume(user, runId)).isEqualTo(new Resumed(runId, 0, 0, 0, 1000));
        advance(runId, 0, 4);
        Resumed resumed = service.resume(user, runId);
        assertThat(resumed).isEqualTo(new Resumed(runId, 4, 26, 26, 1000));
        assertThat(service.resume(user, runId)).isEqualTo(resumed);
        assertThat(ink()).isEqualTo(base + 26);
    }

    @Test
    void 유효_시간은_마지막_활동부터_센다() {
        String runId = service.start(user).runId();
        clock.plusSeconds(6 * 3600);
        assertThat(service.progress(user, runId, 1).granted()).isEqualTo(5);
        clock.plusSeconds(6 * 3600);
        assertThat(service.resume(user, runId).rounds()).isEqualTo(1);
        clock.plusSeconds(1);
        refused("RUN_EXPIRED", () -> service.resume(user, runId));
        refused("RUN_EXPIRED", () -> service.progress(user, runId, 2));
        refused("RUN_EXPIRED", () -> service.finish(user, runId, 2, false));
        assertThat(ink()).isEqualTo(base + 5);
    }

    @Test
    void 끝난_판이나_남의_판은_기록도_이어_하기도_못_한다() {
        String runId = service.start(user).runId();
        clock.plusSeconds(minSeconds(3));
        service.finish(user, runId, 3, false);
        clock.plusSeconds(3600);
        refused("RUN_FINISHED", () -> service.progress(user, runId, 4));
        refused("RUN_FINISHED", () -> service.progress(user, runId, 3));
        refused("RUN_FINISHED", () -> service.resume(user, runId));

        User other = userService.createUser("toss_round_other_" + System.nanoTime(), "남");
        String theirs = service.start(other).runId();
        clock.plusSeconds(3600);
        refused("RUN_NOT_FOUND", () -> service.progress(user, theirs, 1));
        refused("RUN_NOT_FOUND", () -> service.resume(user, theirs));
        refused("RUN_NOT_FOUND", () -> service.resume(user, null));
        refused("BAD_ROUNDS", () -> service.progress(other, theirs, 26));
        refused("BAD_ROUNDS", () -> service.progress(other, theirs, null));
        assertThat(ink()).isEqualTo(base + 18);
    }

    @Test
    void 새_칸이_비어_있는_예전_판도_그대로_센다() {
        play(25);
        String runId = service.start(user).runId();
        clock.plusSeconds(minSeconds(1));
        service.finish(user, runId, 1, false);
        jdbc.update("update round_challenge_run set progress_at = null, paid_date = null, paid_on_date = null, "
                + "finish_earned = null, finish_granted = null where user_id = ?", user.getId());
        assertThat(service.start(user).todayInk()).isEqualTo(530);
        assertThat(service.finish(user, runId, 1, false)).isEqualTo(closed(5, 5, 5, 5, 530, base + 530));
        clock.plusDays(1);
        assertThat(service.start(user).todayInk()).isZero();
    }

    @Test
    void 같은_판에_기록과_끝내기가_겹쳐도_한_번만_준다() throws Exception {
        String runId = service.start(user).runId();
        clock.plusSeconds(3600);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(6);
        try {
            List<Future<Integer>> all = new ArrayList<>();
            for (int i = 0; i < 4; i++) all.add(pool.submit(() -> {
                go.await();
                try {
                    return service.progress(user, runId, 10).granted();
                } catch (CodedException e) {
                    assertThat(e.getCode()).isIn("RUN_FINISHED", "BUSY");
                    return 0;
                }
            }));
            for (int i = 0; i < 2; i++) all.add(pool.submit(() -> {
                go.await();
                try {
                    service.finish(user, runId, 10, false);
                } catch (CodedException e) {
                    assertThat(e.getCode()).isEqualTo("BUSY");
                }
                return 0;
            }));
            go.countDown();
            for (Future<Integer> f : all) assertThat(f.get()).isIn(0, 95);
        } finally {
            pool.shutdownNow();
        }
        assertThat(service.finish(user, runId, 10, false).runGranted()).isEqualTo(95);
        assertThat(ink()).isEqualTo(base + 95);
    }

    @Test
    void 하트를_잃고도_살아남으면_덤을_주고_아니면_주지_않는다() {
        String survived = service.start(user).runId();
        clock.plusSeconds(minSeconds(21));
        assertThat(service.finish(user, survived, 21, true).earned()).isEqualTo(rules.roundInk(21) + 100);
        String fell = service.start(user).runId();
        clock.plusSeconds(minSeconds(21));
        assertThat(service.finish(user, fell, 21, false).earned()).isEqualTo(rules.roundInk(21));
        String tooFew = service.start(user).runId();
        clock.plusSeconds(minSeconds(20));
        assertThat(service.finish(user, tooFew, 20, true).earned()).isEqualTo(rules.roundInk(20));

        clock.plusDays(1);
        String recorded = service.start(user).runId();
        advance(recorded, 0, 24);
        assertThat(service.finish(user, recorded, 24, true)).isEqualTo(new Finished(100, 100, 496, 496, 496, 1000, ink(), 496, 5));
    }

    @Test
    void 광고_보상은_판마다_한_번이고_하루_상한과_따로다() {
        String small = finishedRun(1);
        assertThat(service.adBonus(user, small, null)).isEqualTo(new AdBonus(200, base + 205));
        assertThat(service.adBonus(user, small, null)).isEqualTo(new AdBonus(200, base + 205));
        assertThat(service.finish(user, small, 1, false)).isEqualTo(new Finished(5, 5, 5, 5, 5, 1000, base + 205, 0, 4));
        assertThat(transactions.findByIdempotencyKey("round-challenge-" + small + "-ad").orElseThrow().getAmount()).isEqualTo(200);

        finishedRun(25);
        String capped = finishedRun(25);
        assertThat(service.start(user).todayInk()).isEqualTo(1000);
        assertThat(service.adBonus(user, capped, 15_000L)).isEqualTo(new AdBonus(525, base + 1725));
        assertThat(service.start(user).todayInk()).isEqualTo(1000);
    }

    @Test
    void 광고_보상은_끝난_내_판에서_깬_라운드가_있을_때만_준다() {
        String open = service.start(user).runId();
        refused("RUN_NOT_FINISHED", () -> service.adBonus(user, open, null));
        String none = finishedRun(0);
        assertThat(service.finish(user, none, 0, false).adBonus()).isZero();
        refused("NO_ROUNDS", () -> service.adBonus(user, none, null));
        String mine = finishedRun(3);
        User other = userService.createUser("toss_round_other_" + System.nanoTime(), "남");
        refused("RUN_NOT_FOUND", () -> service.adBonus(other, mine, null));
        refused("RUN_NOT_FOUND", () -> service.adBonus(user, null, null));
        assertThat(ink()).isEqualTo(base + 18);
    }

    @Test
    void 광고_보상은_끝난_뒤_여섯_시간까지_받는다() {
        String onTime = finishedRun(1);
        clock.plusSeconds(6 * 3600);
        assertThat(service.adBonus(user, onTime, null).bonus()).isEqualTo(200);
        String late = finishedRun(1);
        clock.plusSeconds(6 * 3600 + 1);
        refused("RUN_EXPIRED", () -> service.adBonus(user, late, null));
        assertThat(service.finish(user, late, 1, false).adBonus()).isZero();
        assertThat(service.adBonus(user, onTime, null).bonus()).isEqualTo(200);
    }

    @Test
    void 최소_시청_시간을_켜면_짧게_본_광고는_거절한다() {
        String runId = finishedRun(1);
        Object target = AopTestUtils.getUltimateTargetObject(pointService);
        ReflectionTestUtils.setField(target, "adMinWatchMs", 5_000L);
        try {
            refused("AD_SHORT_WATCH", () -> service.adBonus(user, runId, 4_999L));
            assertThat(service.adBonus(user, runId, 5_000L).bonus()).isEqualTo(200);
        } finally {
            ReflectionTestUtils.setField(target, "adMinWatchMs", 0L);
        }
    }

    @Test
    void 광고_보상은_하루_다섯_번이고_날이_바뀌면_다시_센다() {
        clock.setKst("2026-12-24T22:00:00");
        for (int i = 0; i < 5; i++) service.adBonus(user, finishedRun(1), null);
        String sixth = finishedRun(1);
        Finished shown = service.finish(user, sixth, 1, false);
        assertThat(shown.adLeft()).isZero();
        assertThat(shown.adBonus()).isZero();
        refused("AD_LIMIT", () -> service.adBonus(user, sixth, null));
        assertThat(ink()).isEqualTo(base + 6 * 5 + 5 * 200);

        clock.setKst("2026-12-25T00:00:00");
        assertThat(service.finish(user, sixth, 1, false).adLeft()).isEqualTo(5);
        assertThat(service.adBonus(user, sixth, null).bonus()).isEqualTo(200);
        assertThat(service.start(user).todayInk()).isZero();
    }

    @Test
    void 광고_보상이_겹쳐도_판마다_한_번이고_하루_횟수를_넘지_않는다() throws Exception {
        for (int i = 0; i < 3; i++) service.adBonus(user, finishedRun(1), null);
        List<String> ids = List.of(finishedRun(1), finishedRun(1), finishedRun(1));
        int before = ink();
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(6);
        try {
            List<Future<?>> all = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                String id = ids.get(i % 3);
                all.add(pool.submit(() -> {
                    go.await();
                    try {
                        service.adBonus(user, id, null);
                    } catch (CodedException e) {
                        assertThat(e.getCode()).isIn("AD_LIMIT", "BUSY");
                    }
                    return null;
                }));
            }
            go.countDown();
            for (Future<?> f : all) f.get();
        } finally {
            pool.shutdownNow();
        }
        for (String id : ids) {
            try {
                service.adBonus(user, id, null);
            } catch (CodedException e) {
                assertThat(e.getCode()).isEqualTo("AD_LIMIT");
            }
        }
        assertThat(ink()).isEqualTo(before + 400);
    }

    @Test
    void API_살아남아_끝내기와_광고_보상() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).build();
        String bearer = "Bearer " + tokens.issue(user.getTossUserId());
        String runId = service.start(user).runId();
        clock.plusSeconds(minSeconds(21));
        String me = "{\"tossUserId\":\"" + user.getTossUserId() + "\",\"runId\":\"" + runId + "\"";
        int earned = rules.roundInk(21) + 100;
        mvc.perform(post("/api/round-challenge/ad-bonus").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(me + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RUN_NOT_FINISHED"));
        mvc.perform(post("/api/round-challenge/finish").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content(me + ",\"rounds\":21,\"clear\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.earned").value(earned))
                .andExpect(jsonPath("$.adBonus").value(earned))
                .andExpect(jsonPath("$.adLeft").value(5));
        mvc.perform(post("/api/round-challenge/ad-bonus").contentType(MediaType.APPLICATION_JSON).content(me + "}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/round-challenge/ad-bonus").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content(me + ",\"watchMs\":15000}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bonus").value(earned))
                .andExpect(jsonPath("$.ink").value(base + earned * 2));
    }

    @Test
    void API_도중_기록과_이어_하기_응답() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).build();
        String bearer = "Bearer " + tokens.issue(user.getTossUserId());
        String runId = service.start(user).runId();
        clock.plusSeconds(minSeconds(2));
        String body = "{\"tossUserId\":\"" + user.getTossUserId() + "\",\"runId\":\"" + runId + "\",\"rounds\":2}";
        mvc.perform(post("/api/round-challenge/progress").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/round-challenge/progress").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.earned").value(11))
                .andExpect(jsonPath("$.granted").value(11))
                .andExpect(jsonPath("$.runGranted").value(11))
                .andExpect(jsonPath("$.todayInk").value(11))
                .andExpect(jsonPath("$.dailyCap").value(1000))
                .andExpect(jsonPath("$.ink").value(base + 11));
        mvc.perform(post("/api/round-challenge/resume").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.runId").value(runId))
                .andExpect(jsonPath("$.rounds").value(2))
                .andExpect(jsonPath("$.runGranted").value(11))
                .andExpect(jsonPath("$.todayInk").value(11))
                .andExpect(jsonPath("$.dailyCap").value(1000));
        mvc.perform(post("/api/round-challenge/finish").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.granted").value(0))
                .andExpect(jsonPath("$.runEarned").value(11))
                .andExpect(jsonPath("$.runGranted").value(11));
        mvc.perform(post("/api/round-challenge/resume").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RUN_FINISHED"));
    }

    @Test
    void API_로그인한_본인만_시작하고_끝낸다() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).build();
        String id = user.getTossUserId();
        String bearer = "Bearer " + tokens.issue(id);
        String me = "{\"tossUserId\":\"" + id + "\"";
        mvc.perform(post("/api/round-challenge/start").contentType(MediaType.APPLICATION_JSON).content(me + "}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/round-challenge/start").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"tossUserId\":\"someone\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/round-challenge/start").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON).content(me + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.runId").isString())
                .andExpect(jsonPath("$.todayInk").value(0))
                .andExpect(jsonPath("$.dailyCap").value(1000));

        String finish = me + ",\"runId\":\"" + service.start(user).runId() + "\",\"rounds\":1}";
        mvc.perform(post("/api/round-challenge/finish").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON).content(finish))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOO_FAST"))
                .andExpect(jsonPath("$.message").isString());
        clock.plusSeconds(minSeconds(1));
        mvc.perform(post("/api/round-challenge/finish").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON).content(finish))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.earned").value(5))
                .andExpect(jsonPath("$.granted").value(5))
                .andExpect(jsonPath("$.todayInk").value(5))
                .andExpect(jsonPath("$.dailyCap").value(1000))
                .andExpect(jsonPath("$.ink").value(base + 5));
    }
}
