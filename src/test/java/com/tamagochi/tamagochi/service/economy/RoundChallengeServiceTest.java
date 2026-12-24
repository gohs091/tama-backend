package com.tamagochi.tamagochi.service.economy;

import com.tamagochi.tamagochi.domain.economy.RoundChallengeRules;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.economy.RoundChallengeRunRepository;
import com.tamagochi.tamagochi.repository.point.PointTransactionRepository;
import com.tamagochi.tamagochi.repository.point.PointWalletRepository;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
import com.tamagochi.tamagochi.service.economy.RoundChallengeService.Finished;
import com.tamagochi.tamagochi.service.economy.RoundChallengeService.Progressed;
import com.tamagochi.tamagochi.service.economy.RoundChallengeService.Resumed;
import com.tamagochi.tamagochi.service.economy.RoundChallengeService.Started;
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
        return service.finish(user, runId, rounds);
    }

    private static void refused(String code, ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(CodedException.class, e -> assertThat(e.getCode()).isEqualTo(code));
    }

    @Test
    void 깬_라운드만큼_잉크를_주고_기록을_남긴다() {
        assertThat(play(0)).isEqualTo(new Finished(0, 0, 0, 0, 0, 1000, base));
        assertThat(play(1)).isEqualTo(new Finished(5, 5, 5, 5, 5, 1000, base + 5));
        assertThat(play(24)).isEqualTo(new Finished(396, 396, 396, 396, 401, 1000, base + 401));
        Started next = service.start(user);
        assertThat(next.todayInk()).isEqualTo(401);
        assertThat(next.dailyCap()).isEqualTo(1000);
        clock.plusSeconds(minSeconds(25));
        assertThat(service.finish(user, next.runId(), 25)).isEqualTo(new Finished(525, 525, 525, 525, 926, 1000, base + 926));
        assertThat(ink()).isEqualTo(base + 926);
        assertThat(transactions.findByIdempotencyKey("round-challenge-" + next.runId()).orElseThrow().getAmount()).isEqualTo(525);
    }

    @Test
    void 하루_상한에서_잘리고_그_뒤로는_0을_주며_날이_바뀌면_다시_센다() {
        assertThat(play(25).granted()).isEqualTo(525);
        assertThat(play(25)).isEqualTo(new Finished(525, 475, 525, 475, 1000, 1000, base + 1000));
        assertThat(play(25)).isEqualTo(new Finished(525, 0, 525, 0, 1000, 1000, base + 1000));
        assertThat(service.start(user).todayInk()).isEqualTo(1000);

        clock.setKst("2026-12-24T23:58:00");
        String overnight = service.start(user).runId();
        clock.setKst("2026-12-25T00:03:00");
        assertThat(service.start(user).todayInk()).isZero();
        assertThat(service.finish(user, overnight, 25)).isEqualTo(new Finished(525, 525, 525, 525, 525, 1000, base + 1525));
    }

    @Test
    void 끝난_판을_다시_보내면_같은_응답을_주고_잉크는_한_번만_준다() {
        String runId = service.start(user).runId();
        clock.plusSeconds(minSeconds(25));
        Finished first = service.finish(user, runId, 25);
        assertThat(service.finish(user, runId, 25)).isEqualTo(first);
        assertThat(service.finish(user, runId, 3)).isEqualTo(first);
        assertThat(ink()).isEqualTo(base + 525);
        clock.plusSeconds(7 * 3600);
        assertThat(service.finish(user, runId, 25)).isEqualTo(first);
    }

    @Test
    void 남의_판과_없는_판은_찾을_수_없다() {
        User other = userService.createUser("toss_round_other_" + System.nanoTime(), "남");
        String theirs = service.start(other).runId();
        clock.plusSeconds(minSeconds(25));
        refused("RUN_NOT_FOUND", () -> service.finish(user, theirs, 25));
        refused("RUN_NOT_FOUND", () -> service.finish(user, "nope", 25));
        refused("RUN_NOT_FOUND", () -> service.finish(user, null, 25));
        assertThat(runs.findById(theirs).orElseThrow().finished()).isFalse();
        assertThat(service.finish(other, theirs, 25).granted()).isEqualTo(525);
        assertThat(ink()).isEqualTo(base);
    }

    @Test
    void 범위_밖_라운드는_거절한다() {
        String runId = service.start(user).runId();
        clock.plusSeconds(3600);
        refused("BAD_ROUNDS", () -> service.finish(user, runId, -1));
        refused("BAD_ROUNDS", () -> service.finish(user, runId, 26));
        refused("BAD_ROUNDS", () -> service.finish(user, runId, null));
        assertThat(service.finish(user, runId, 25).granted()).isEqualTo(525);
    }

    @Test
    void 너무_빠르면_거절하고_시간이_차면_받는다() {
        String runId = service.start(user).runId();
        clock.plusSeconds(minSeconds(25) - 1);
        refused("TOO_FAST", () -> service.finish(user, runId, 25));
        assertThat(ink()).isEqualTo(base);
        clock.plusSeconds(1);
        assertThat(service.finish(user, runId, 25).granted()).isEqualTo(525);
    }

    @Test
    void 여섯_시간까지만_받는다() {
        String onTime = service.start(user).runId();
        String late = service.start(user).runId();
        clock.plusSeconds(6 * 3600);
        assertThat(service.finish(user, onTime, 1).granted()).isEqualTo(5);
        clock.plusSeconds(1);
        refused("RUN_EXPIRED", () -> service.finish(user, late, 1));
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
                return service.finish(user, id, 25);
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
        Finished first = service.finish(user, runId, 25);
        assertThat(first).isEqualTo(new Finished(430, 430, 525, 525, 525, 1000, base + 525));
        assertThat(service.finish(user, runId, 25)).isEqualTo(first);
        assertThat(ink()).isEqualTo(base + 525);
    }

    @Test
    void 스물다섯까지_기록했으면_끝낼_때_덤만_준다() {
        String runId = service.start(user).runId();
        assertThat(advance(runId, 0, 25).runGranted()).isEqualTo(425);
        assertThat(service.finish(user, runId, 25)).isEqualTo(new Finished(100, 100, 525, 525, 525, 1000, base + 525));
    }

    @Test
    void 기록보다_적은_라운드로_끝내도_준_잉크는_그대로다() {
        String runId = service.start(user).runId();
        advance(runId, 0, 10);
        assertThat(service.finish(user, runId, 8)).isEqualTo(new Finished(0, 0, 95, 95, 95, 1000, base + 95));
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
        assertThat(service.finish(user, runId, 12)).isEqualTo(new Finished(16, 16, 126, 95, 16, 1000, base + 1016));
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
        assertThat(service.finish(user, runId, 25)).isEqualTo(new Finished(399, 399, 525, 525, 430, 1000, base + 525));
        assertThat(service.start(user).todayInk()).isEqualTo(430);
    }

    @Test
    void 너무_빠른지는_직전_기록부터_늘어난_라운드로_본다() {
        String runId = service.start(user).runId();
        clock.plusSeconds(3600);
        service.progress(user, runId, 5);
        clock.plusSeconds(minSeconds(2) - 1);
        refused("TOO_FAST", () -> service.progress(user, runId, 7));
        refused("TOO_FAST", () -> service.finish(user, runId, 7));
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
        refused("RUN_EXPIRED", () -> service.finish(user, runId, 2));
        assertThat(ink()).isEqualTo(base + 5);
    }

    @Test
    void 끝난_판이나_남의_판은_기록도_이어_하기도_못_한다() {
        String runId = service.start(user).runId();
        clock.plusSeconds(minSeconds(3));
        service.finish(user, runId, 3);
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
        service.finish(user, runId, 1);
        jdbc.update("update round_challenge_run set progress_at = null, paid_date = null, paid_on_date = null, "
                + "finish_earned = null, finish_granted = null where user_id = ?", user.getId());
        assertThat(service.start(user).todayInk()).isEqualTo(530);
        assertThat(service.finish(user, runId, 1)).isEqualTo(new Finished(5, 5, 5, 5, 530, 1000, base + 530));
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
                    service.finish(user, runId, 10);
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
        assertThat(service.finish(user, runId, 10).runGranted()).isEqualTo(95);
        assertThat(ink()).isEqualTo(base + 95);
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
