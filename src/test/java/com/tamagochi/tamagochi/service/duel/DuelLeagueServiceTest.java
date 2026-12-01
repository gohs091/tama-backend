package com.tamagochi.tamagochi.service.duel;

import com.tamagochi.tamagochi.domain.duel.DuelLeague;
import com.tamagochi.tamagochi.domain.duel.DuelLeagueEntry;
import com.tamagochi.tamagochi.domain.duel.DuelMatch;
import com.tamagochi.tamagochi.domain.duel.engine.DuelMatchView;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.duel.DuelLeagueEntryRepository;
import com.tamagochi.tamagochi.repository.duel.DuelLeagueGameRepository;
import com.tamagochi.tamagochi.repository.duel.DuelLeagueRepository;
import com.tamagochi.tamagochi.repository.duel.DuelMatchRepository;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
import com.tamagochi.tamagochi.service.duel.DuelLeagueViews.*;
import com.tamagochi.tamagochi.service.duel.DuelViews.MatchView;
import com.tamagochi.tamagochi.service.economy.EconomyTestClock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 매일 대회 (진짜 DB, 시계를 옮긴다): 신청 · 취소 · 밤 9시 출발 · 2명 아래면 열리지 않음 · 출발 때 뜬 가방 · 정원이 차면 바로 출발하고 다음 회차 · 멱등 · API.
 * 테스트마다 다른 날을 쓴다 (대회는 날마다 따로라 서로 섞이지 않는다). 30초 점검은 application-test.yml 이 멀리 미뤄 테스트가 직접 부른다.
 * 스프링 문맥을 늘리지 않으려고 같은 앱(DuelPvpTestSupport)을 쓰고 대회 서비스의 시계만 바꿨다 돌려 놓는다.
 */
class DuelLeagueServiceTest extends DuelPvpTestSupport {

    @Autowired DuelLeagueService service;
    @Autowired DuelLeagueRepository leagues;
    @Autowired DuelLeagueEntryRepository entries;
    @Autowired DuelLeagueGameRepository games;
    @Autowired DuelMatchRepository matches;
    @Autowired DuelMatchBook book;
    @Autowired MockMvc mvc;
    @Autowired AuthTokenService tokens;
    @Autowired com.tamagochi.tamagochi.repository.point.PointWalletRepository wallets;
    @Autowired com.tamagochi.tamagochi.repository.point.PointTransactionRepository pointTxs;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

    private final EconomyTestClock clock = new EconomyTestClock();
    private java.time.Clock before;

    @org.junit.jupiter.api.BeforeEach
    void useTestClock() {
        before = service.clock();
        service.useClock(clock);
    }

    @org.junit.jupiter.api.AfterEach
    void restoreClock() {
        service.useClock(before);
    }

    private DuelLeague league(Long id) {
        return leagues.findById(id).orElseThrow();
    }

    @Test
    @DisplayName("신청 · 다시 신청(그대로) · 취소 · 취소할 것 없음, 못 나가는 사람은 400")
    void enterCancel() {
        clock.setKst("2026-12-10T12:00:00");
        User a = adult("e1", "꼬마"), b = child("e2", "콩");
        LeagueToday t0 = service.today(a);
        assertThat(t0.day()).isEqualTo(LocalDate.of(2026, 12, 10));
        assertThat(t0.leagueId()).isNull();
        assertThat(t0.count()).isZero();
        assertThat(t0.entered()).isFalse();
        assertThat(t0.canEnter()).isTrue();
        assertThat(t0.startsAt()).isEqualTo("2026-12-10T21:00:00");

        LeagueToday t1 = service.enter(a);
        assertThat(t1.entered()).isTrue();
        assertThat(t1.count()).isEqualTo(1);
        assertThat(t1.round()).isEqualTo(1);
        assertThat(service.enter(a).count()).isEqualTo(1);   // 두 번 들어가지 않는다
        assertThat(service.enter(b).count()).isEqualTo(2);
        assertThat(service.today(b).leagueId()).isEqualTo(t1.leagueId());

        LeagueToday t2 = service.cancel(a);
        assertThat(t2.entered()).isFalse();
        assertThat(t2.count()).isEqualTo(1);
        assertThatThrownBy(() -> service.cancel(a)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "NOT_ENTERED");

        User none = user("e3");
        assertThatThrownBy(() -> service.enter(none)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "NO_PET");
        User half = user("e4");
        pet(half, EvolutionStage.ADULT, "반");
        assertThat(service.today(half).need()).isEqualTo("BAG_NOT_READY");
        assertThatThrownBy(() -> service.enter(half)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "BAG_NOT_READY");

        // 밤 9시가 지나 신청하면 다음 날 대회
        clock.setKst("2026-12-10T21:00:01");
        User c = adult("e5", "늦");
        LeagueToday late = service.enter(c);
        assertThat(late.day()).isEqualTo(LocalDate.of(2026, 12, 11));
        assertThat(late.leagueId()).isNotEqualTo(t1.leagueId());
    }

    @Test
    @DisplayName("밤 9시 전에는 출발하지 않고, 9시가 되면 출발해 끝까지 계산한다. 출발 때 가방이 빈 사람은 빠진다")
    void clockDeparture() throws Exception {
        clock.setKst("2026-12-20T09:00:00");
        User a = adult("c1", "꼬마"), b = child("c2", "콩"), c = adult("c3", "달"), d = adult("c4", "빠짐");
        for (User u : List.of(a, b, c, d)) service.enter(u);
        Long id = service.today(a).leagueId();
        service.sweep();
        assertThat(league(id).getStatus()).isEqualTo("OPEN");

        // d 가 가방을 비운다 → 출발 때 빠진다
        Tamagotchi pd = pets.findActiveByUserId(d.getId()).orElseThrow();
        bag(d, pd, Arrays.asList("border", null, null, null, null), "allin");
        assertThat(book.ready(d).need()).isEqualTo("BAG_NOT_READY");
        clock.setKst("2026-12-20T21:00:00");
        service.sweep();
        DuelLeague l = league(id);
        assertThat(l.getStatus()).isEqualTo("DONE");
        assertThat(l.getStartedBy()).isEqualTo("CLOCK");
        assertThat(l.getEntrants()).isEqualTo(3);
        assertThat(l.getFormat()).isEqualTo("ROUND_ROBIN");

        LeagueResult r = service.result(id, a.getId()).orElseThrow();
        assertThat(r.status()).isEqualTo("DONE");
        assertThat(r.players()).hasSize(3);
        assertThat(r.players()).extracting(LeaguePlayer::rank).containsExactly(1, 2, 3);
        assertThat(r.games()).hasSize(3);
        assertThat(r.myMatches()).hasSize(2);
        assertThat(r.me()).isNotNull();
        // 빠진 사람: 결과에 없고 내 지난 대회에 까닭이 남는다
        LeagueRecent dr = service.today(d).recent().get(0);
        assertThat(dr.leagueId()).isEqualTo(id);
        assertThat(dr.dropped()).isEqualTo("BAG_NOT_READY");
        assertThat(dr.rank()).isNull();
        LeagueRecent ar = service.today(a).recent().get(0);
        assertThat(ar.status()).isEqualTo("DONE");
        assertThat(ar.rank()).isBetween(1, 3);
        assertThat(ar.entrants()).isEqualTo(3);

        // 내 판은 내 기준으로 가려서 본다 (대회 판)
        MatchView v = book.view(r.myMatches().get(0), a.getId()).orElseThrow();
        assertThat(v.kind()).isEqualTo("LEAGUE");
        assertThat(v.match().sides().get(1 - v.you()).plan()).isNull();
        assertThat(v.match().sides().get(v.you()).plan()).isEqualTo("save");
        // 남의 판은 못 본다
        Long othersMatch = games.findByLeagueIdOrderByIdAsc(id).stream().map(g -> g.getMatchId()).filter(m -> !r.myMatches().contains(m)).findFirst().orElseThrow();
        assertThat(book.view(othersMatch, a.getId())).isEmpty();

        // 다시 불러도 그대로 (멱등)
        long g = games.count(), m = matches.count();
        service.sweep();
        service.runDue(id);
        assertThat(games.count()).isEqualTo(g);
        assertThat(matches.count()).isEqualTo(m);
    }

    @Test
    @DisplayName("출발 때 뜬 가방을 대회 내내 쓴다 (출발 뒤에 가방을 바꿔도 안 쓰인다). 출발 뒤에는 취소할 수 없다")
    void snapshotAtDeparture() {
        clock.setKst("2026-12-12T10:00:00");
        User a = adult("s1", "꼬마"), b = adult("s2", "달");
        service.enter(a);
        service.enter(b);
        Long id = service.today(a).leagueId();
        clock.setKst("2026-12-12T21:00:00");
        service.departOnly(id);
        assertThat(league(id).getStatus()).isEqualTo("RUNNING");
        assertThatThrownBy(() -> service.cancel(a)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "NOT_ENTERED");

        // 출발 뒤에 가방을 바꾼다 → 서버가 다시 시작해 RUNNING 을 계산해도 출발 때 가방
        Tamagotchi pa = pets.findActiveByUserId(a.getId()).orElseThrow();
        bag(a, pa, List.of("giant", "curse", "stC", "sip", "bet"), "counter");
        service.sweep();
        assertThat(league(id).getStatus()).isEqualTo("DONE");
        LeagueResult r = service.result(id, a.getId()).orElseThrow();
        assertThat(r.format().kind()).isEqualTo("FINAL_ONLY");
        assertThat(r.games()).hasSize(1);
        assertThat(r.games().get(0).stage()).isEqualTo("FINAL");
        MatchView v = book.view(r.myMatches().get(0), a.getId()).orElseThrow();
        assertThat(v.match().sides().get(v.you()).deck()).extracting(DuelMatchView.DeckCard::card).containsExactlyElementsOf(BAG_ADULT);
        assertThat(v.match().sides().get(v.you()).plan()).isEqualTo("save");
        DuelMatch row = matches.findById(r.myMatches().get(0)).orElseThrow();
        assertThat(row.getKind()).isEqualTo("LEAGUE");
        assertThat(row.getLeagueId()).isEqualTo(id);
    }

    @Test
    @DisplayName("밤 9시에 2명이 안 되면 열리지 않고(TOO_FEW) 신청은 사라진다 (다음 날로 넘기지 않는다)")
    void tooFew() {
        clock.setKst("2026-12-13T10:00:00");
        User a = adult("f1", "혼자");
        service.enter(a);
        Long id = service.today(a).leagueId();
        clock.setKst("2026-12-13T21:00:30");
        service.sweep();
        DuelLeague l = league(id);
        assertThat(l.getStatus()).isEqualTo("CANCELLED");
        assertThat(l.getReason()).isEqualTo("TOO_FEW");
        LeagueToday t = service.today(a);
        assertThat(t.entered()).isFalse();
        assertThat(t.day()).isEqualTo(LocalDate.of(2026, 12, 14));
        assertThat(t.recent().get(0).status()).isEqualTo("CANCELLED");
        assertThat(t.recent().get(0).reason()).isEqualTo("TOO_FEW");
        assertThat(service.result(id, a.getId()).orElseThrow().players()).isEmpty();
        assertThat(service.result(id, a.getId()).orElseThrow().prize()).isNull();   // 열리지 않은 대회는 보상 없음
        assertThat(t.recent().get(0).prize()).isNull();
    }

    @Test
    @DisplayName("정원(32명)이 차는 순간 출발해 끝까지 계산하고, 그날 다음 회차를 받는다 (한 사람이 많아야 7판)")
    void fullDeparture() {
        clock.setKst("2026-12-14T08:00:00");
        List<User> people = new ArrayList<>();
        for (int k = 0; k < DuelLeagueService.CAP; k++) people.add(k % 2 == 0 ? adult("x" + k, "끄" + k) : child("x" + k, "끄" + k));
        LeagueToday last = null;
        for (User u : people) last = service.enter(u);
        Long id = entries.findByUserIdOrderByIdDesc(people.get(0).getId(), org.springframework.data.domain.PageRequest.of(0, 1)).get(0).getLeagueId();
        assertThat(last.leagueId()).isEqualTo(id);
        await().atMost(Duration.ofSeconds(60)).until(() -> "DONE".equals(league(id).getStatus()));
        DuelLeague l = league(id);
        assertThat(l.getStartedBy()).isEqualTo("FULL");
        assertThat(l.getEntrants()).isEqualTo(32);
        assertThat(l.getFormat()).isEqualTo("SWISS");
        assertThat(l.getCut()).isEqualTo(8);

        LeagueResult r = service.result(id, people.get(5).getId()).orElseThrow();
        assertThat(r.players()).hasSize(32);
        assertThat(r.players().get(0).rank()).isEqualTo(1);
        assertThat(r.myMatches().size()).isBetween(4, 7);
        assertThat(r.games().stream().filter(g -> g.stage().equals("FINAL")).count()).isEqualTo(7);
        for (LeaguePlayer p : r.players()) {
            long n = r.games().stream().filter(g -> g.matchId() != null && (p.no() == g.a() || Integer.valueOf(p.no()).equals(g.b()))).count();
            assertThat(n).isBetween(4L, 7L);
        }

        // 그날 다음 회차
        User next = adult("x-next", "다음");
        LeagueToday t = service.enter(next);
        assertThat(t.leagueId()).isNotEqualTo(id);
        assertThat(t.round()).isEqualTo(2);
        assertThat(t.day()).isEqualTo(LocalDate.of(2026, 12, 14));
        assertThat(t.count()).isEqualTo(1);
        // 출발한 대회의 사람은 새로 신청할 수 있다
        assertThat(service.enter(people.get(0)).leagueId()).isEqualTo(t.leagueId());
        List<DuelLeagueEntry> e = entries.findByLeagueIdOrderByIdAsc(t.leagueId());
        assertThat(e).hasSize(2);
    }

    @Test
    @DisplayName("API: 오늘 · 신청 · 취소 · 결과, 못 나가면 400 코드, 없는 대회는 404 LEAGUE_NOT_FOUND")
    void api() throws Exception {
        clock.setKst("2026-12-15T12:00:00");
        User a = adult("api1", "꼬마"), half = user("api2");
        pet(half, EvolutionStage.ADULT, "반");
        String bearer = "Bearer " + tokens.issue(a.getTossUserId());
        mvc.perform(get("/api/duel/league/today/" + a.getTossUserId()).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.day").value("2026-12-15"))
                .andExpect(jsonPath("$.cap").value(32))
                .andExpect(jsonPath("$.startsAt").value("2026-12-15T21:00:00"))
                .andExpect(jsonPath("$.entered").value(false))
                .andExpect(jsonPath("$.canEnter").value(true));
        mvc.perform(post("/api/duel/league/entry").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tossUserId\":\"" + a.getTossUserId() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entered").value(true))
                .andExpect(jsonPath("$.count").value(1));
        mvc.perform(post("/api/duel/league/entry").header("Authorization", "Bearer " + tokens.issue(half.getTossUserId())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tossUserId\":\"" + half.getTossUserId() + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAG_NOT_READY"));
        Long id = service.today(a).leagueId();
        mvc.perform(get("/api/duel/league/result/" + id + "/" + a.getTossUserId()).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.players").isEmpty());
        mvc.perform(post("/api/duel/league/cancel").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tossUserId\":\"" + a.getTossUserId() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entered").value(false));
        mvc.perform(post("/api/duel/league/cancel").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tossUserId\":\"" + a.getTossUserId() + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NOT_ENTERED"));
        mvc.perform(get("/api/duel/league/result/999999/" + a.getTossUserId()).header("Authorization", bearer))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LEAGUE_NOT_FOUND"));
    }

    // ── 우승 보상

    private int ink(User u) {
        return wallets.findByUserId(u.getId()).orElseThrow().getBalance();
    }

    private int red(User u) {
        return wallets.findByUserId(u.getId()).orElseThrow().redInkBalance();
    }

    /** 2명 대회를 열어 끝낸다 */
    private Long twoPlayerLeague(String day, User a, User b) {
        clock.setKst(day + "T10:00:00");
        service.enter(a);
        service.enter(b);
        Long id = service.today(a).leagueId();
        clock.setKst(day + "T21:00:00");
        service.sweep();
        assertThat(league(id).getStatus()).isEqualTo("DONE");
        return id;
    }

    @Test
    @DisplayName("우승자 한 명에게 검은 잉크 1000 · 붉은 잉크 10 을 한 번만 (다시 불리거나 서버가 다시 시작해도), 결과에 보상이 실린다")
    void prizePaidOnce() {
        User a = adult("pz1", "꼬마"), b = adult("pz2", "달");
        int inkA = ink(a), redA = red(a), inkB = ink(b), redB = red(b);
        Long id = twoPlayerLeague("2026-12-21", a, b);

        DuelLeague l = league(id);
        assertThat(l.getPrizeState()).isEqualTo("PAID");
        LeagueResult r = service.result(id, a.getId()).orElseThrow();
        int winnerNo = r.players().get(0).no();
        assertThat(r.prize()).isEqualTo(new LeaguePrize(winnerNo, 1000, 10, "PAID"));
        User winner = r.players().get(0).me() ? a : b, loser = winner == a ? b : a;
        assertThat(ink(winner)).isEqualTo((winner == a ? inkA : inkB) + 1000);
        assertThat(red(winner)).isEqualTo((winner == a ? redA : redB) + 10);
        assertThat(ink(loser)).isEqualTo(winner == a ? inkB : inkA);
        assertThat(red(loser)).isEqualTo(winner == a ? redB : redA);
        assertThat(pointTxs.findByIdempotencyKey("league-prize-" + id + "-ink")).isPresent();
        assertThat(pointTxs.findByIdempotencyKey("league-prize-" + id + "-red")).get().extracting(t -> t.getCurrency()).isEqualTo("RED");
        // 내 지난 대회: 우승자만 보상이 보인다
        assertThat(service.today(winner).recent().get(0).prize()).isEqualTo(new LeaguePrize(winnerNo, 1000, 10, "PAID"));
        assertThat(service.today(loser).recent().get(0).prize()).isNull();

        // 두 번 불려도 · 서버가 다시 시작해 줄 것(PENDING)으로 보여도 같은 키라 한 번만
        service.runDue(id);
        service.payPrize(id);
        jdbc.update("update duel_league set prize_state = 'PENDING' where id = ?", id);
        service.sweep();
        assertThat(league(id).getPrizeState()).isEqualTo("PAID");
        assertThat(ink(winner)).isEqualTo((winner == a ? inkA : inkB) + 1000);
        assertThat(red(winner)).isEqualTo((winner == a ? redA : redB) + 10);
    }

    @Test
    @DisplayName("우승자의 지갑이 없으면 로그만 남기고 SKIPPED, 대회는 끝난다")
    void prizeNoWallet() {
        User a = adult("pw1", "꼬마"), b = adult("pw2", "달");
        wallets.delete(wallets.findByUserId(a.getId()).orElseThrow());
        wallets.delete(wallets.findByUserId(b.getId()).orElseThrow());
        Long id = twoPlayerLeague("2026-12-22", a, b);
        DuelLeague l = league(id);
        assertThat(l.getStatus()).isEqualTo("DONE");
        assertThat(l.getPrizeState()).isEqualTo("SKIPPED");
        assertThat(l.getPrizeNote()).isEqualTo("NO_WALLET");
        assertThat(service.result(id, a.getId()).orElseThrow().prize().state()).isEqualTo("SKIPPED");
        assertThat(pointTxs.findByIdempotencyKey("league-prize-" + id + "-ink")).isEmpty();
    }
}
