package com.tamagochi.tamagochi.service.duel;

import com.tamagochi.tamagochi.controller.duel.DuelPublicFinalController;
import com.tamagochi.tamagochi.domain.duel.DuelLeague;
import com.tamagochi.tamagochi.domain.duel.DuelLeagueEntry;
import com.tamagochi.tamagochi.domain.duel.DuelLeagueGame;
import com.tamagochi.tamagochi.domain.duel.DuelMatch;
import com.tamagochi.tamagochi.domain.duel.engine.DuelMatchView;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.duel.DuelLeagueEntryRepository;
import com.tamagochi.tamagochi.repository.duel.DuelLeagueGameRepository;
import com.tamagochi.tamagochi.repository.duel.DuelLeagueRepository;
import com.tamagochi.tamagochi.repository.duel.DuelMatchRepository;
import com.tamagochi.tamagochi.repository.user.UserRepository;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.duel.DuelLeagueViews.PublicFinal;
import com.tamagochi.tamagochi.service.economy.EconomyTestClock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 지난 결승 다시 보기 (GET /api/duel/league/final/latest): 대회에 안 나간 사람도 가장 최근에 끝난 대회의 결승을 본다.
 * 같은 앱(DuelPvpTestSupport)이라 다른 대회 테스트의 대회도 DB 에 있다: 이 테스트의 대회는 그보다 늦은 날(2027년)에 하나씩 뒤로 열어 늘 "가장 최근"이 되게 한다.
 */
class DuelPublicFinalTest extends DuelPvpTestSupport {

    /** 테스트마다 하루씩 뒤 (실행 차례와 상관없이 나중에 연 대회가 가장 최근) */
    private static final AtomicInteger DAY = new AtomicInteger();

    @Autowired DuelLeagueService leagueService;
    @Autowired DuelPublicFinalService service;
    @Autowired DuelLeagueRepository leagues;
    @Autowired DuelLeagueEntryRepository entries;
    @Autowired DuelLeagueGameRepository games;
    @Autowired DuelMatchRepository matches;
    @Autowired MockMvc mvc;
    @Autowired AuthTokenService tokens;
    @Autowired UserRepository users;

    private final EconomyTestClock clock = new EconomyTestClock();
    private java.time.Clock before;

    @BeforeEach
    void useTestClock() {
        before = leagueService.clock();
        leagueService.useClock(clock);
        service.forget();
    }

    @AfterEach
    void restoreClock() {
        leagueService.useClock(before);
        service.forget();
    }

    private String nextDay() {
        return LocalDate.of(2027, 1, 1).plusDays(DAY.getAndIncrement()).toString();
    }

    /** 이 사람들로 대회를 열어 끝낸다 */
    private DuelLeague play(List<User> people) {
        String day = nextDay();
        clock.setKst(day + "T10:00:00");
        for (User u : people) leagueService.enter(u);
        Long id = leagueService.today(people.get(0)).leagueId();
        clock.setKst(day + "T21:00:00");
        leagueService.sweep();
        DuelLeague l = leagues.findById(id).orElseThrow();
        assertThat(l.getStatus()).isEqualTo(DuelLeague.DONE);
        return l;
    }

    private List<User> people(String tag, int n) {
        List<User> out = new ArrayList<>();
        for (int k = 0; k < n; k++) out.add(k % 2 == 0 ? adult(tag + k, "끄" + k) : child(tag + k, "끄" + k));
        return out;
    }

    private DuelLeagueEntry entry(Long id) {
        return entries.findById(id).orElseThrow();
    }

    /** 두 쪽 가방에 그 판에서 켜진 계책만 보이고 작전은 없다 */
    private static void bothMasked(DuelMatchView.Match m) {
        for (int side = 0; side < 2; side++) {
            Set<String> seen = DuelMatchMask.revealed(m, side);
            DuelMatchView.Side s = m.sides().get(side);
            assertThat(s.plan()).as("side " + side + " plan").isNull();
            for (DuelMatchView.DeckCard c : s.deck()) {
                if (c.card() != null) assertThat(seen).as("side " + side + " deck").contains(c.card());
            }
        }
    }

    @Test
    @DisplayName("2명 대회: 안 나간 사람도 결승을 우승자 쪽 기준으로 본다 (두 가방 다 가림, 60초 캐시). 기존 판 보기는 여전히 그 판의 두 사람만")
    void twoPlayers() throws Exception {
        List<User> two = people("pf2_", 2);
        DuelLeague l = play(two);
        DuelLeagueGame g = games.findByLeagueIdOrderByIdAsc(l.getId()).get(0);
        DuelMatch row = matches.findById(g.getMatchId()).orElseThrow();
        User champ = two.stream().filter(u -> u.getId().equals(entry(g.getWinnerEntryId()).getUserId())).findFirst().orElseThrow();
        User runner = two.stream().filter(u -> u != champ).findFirst().orElseThrow();

        PublicFinal f = service.latest().orElseThrow();
        assertThat(f.matchId()).isEqualTo(row.getId());
        assertThat(f.kind()).isEqualTo(DuelMatch.LEAGUE);
        assertThat(f.you()).isEqualTo(row.getWinner());
        assertThat(f.won()).isTrue();
        assertThat(f.player().nickname()).isEqualTo(champ.getNickname());
        assertThat(f.foe().nickname()).isEqualTo(runner.getNickname());
        assertThat(f.replayable()).isTrue();
        assertThat(f.result().turns()).isEqualTo(row.getTurns());
        assertThat(f.league().leagueId()).isEqualTo(l.getId());
        assertThat(f.league().stage()).isEqualTo(DuelLeaguePlan.STAGE_FINAL);
        assertThat(f.league().format()).isEqualTo(DuelLeaguePlan.FINAL_ONLY);
        assertThat(f.league().entrants()).isEqualTo(2);
        bothMasked(f.match());

        User outsider = user("pf2_out");
        String bearer = "Bearer " + tokens.issue(outsider.getTossUserId());
        mvc.perform(get("/api/duel/league/final/latest/" + outsider.getTossUserId()).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "max-age=60, private"))
                .andExpect(jsonPath("$.matchId").value(row.getId()))
                .andExpect(jsonPath("$.you").value(row.getWinner()))
                .andExpect(jsonPath("$.won").value(true))
                .andExpect(jsonPath("$.replayable").value(true))
                .andExpect(jsonPath("$.foe.nickname").value(runner.getNickname()))
                .andExpect(jsonPath("$.player.nickname").value(champ.getNickname()))
                .andExpect(jsonPath("$.match.sides.length()").value(2))
                .andExpect(jsonPath("$.match.sides[0].plan").doesNotExist())
                .andExpect(jsonPath("$.match.sides[1].plan").doesNotExist())
                .andExpect(jsonPath("$.league.leagueId").value(l.getId()))
                .andExpect(jsonPath("$.league.day").value(l.getLeagueDay().toString()));
        // 다른 사람 이름으로는 못 부른다 (로그인한 본인만)
        mvc.perform(get("/api/duel/league/final/latest/" + champ.getTossUserId()).header("Authorization", bearer))
                .andExpect(status().isForbidden());
        // 기존 판 보기는 그대로: 판에 안 낀 사람은 404
        mvc.perform(get("/api/duel/match/" + row.getId() + "/" + outsider.getTossUserId()).header("Authorization", bearer))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("3명 대회(리그, 결선 없음): 1위와 2위가 맞붙은 판을 결승으로 본다")
    void roundRobin() {
        DuelLeague l = play(people("pf3_", 3));
        assertThat(l.getFormat()).isEqualTo(DuelLeaguePlan.ROUND_ROBIN);
        Long first = null, second = null;
        for (DuelLeagueEntry e : entries.findByLeagueIdOrderByIdAsc(l.getId())) {
            if (Integer.valueOf(1).equals(e.getFinalRank())) first = e.getId();
            if (Integer.valueOf(2).equals(e.getFinalRank())) second = e.getId();
        }
        PublicFinal f = service.latest().orElseThrow();
        assertThat(f.league().leagueId()).isEqualTo(l.getId());
        assertThat(f.league().stage()).isEqualTo(DuelLeaguePlan.STAGE_LEAGUE);
        DuelLeagueGame g = games.findByLeagueIdOrderByIdAsc(l.getId()).stream().filter(x -> x.getMatchId() != null && f.matchId() == x.getMatchId()).findFirst().orElseThrow();
        assertThat(Set.of(g.getAEntryId(), g.getBEntryId())).containsExactlyInAnyOrder(first, second);
        bothMasked(f.match());
    }

    @Test
    @DisplayName("5명 대회(스위스 + 결선): 결선 마지막 판, 우승자 쪽 기준. 그 뒤 열리지 않은(2명 아래) 대회는 건너뛴다")
    void swissThenCancelled() {
        DuelLeague l = play(people("pf5_", 5));
        assertThat(l.getFormat()).isEqualTo(DuelLeaguePlan.SWISS);
        List<DuelLeagueGame> fin = games.findByLeagueIdOrderByIdAsc(l.getId()).stream().filter(x -> DuelLeaguePlan.STAGE_FINAL.equals(x.getStage())).toList();
        DuelLeagueGame last = fin.get(fin.size() - 1);
        PublicFinal f = service.latest().orElseThrow();
        assertThat(f.matchId()).isEqualTo(last.getMatchId());
        assertThat(f.league().stage()).isEqualTo(DuelLeaguePlan.STAGE_FINAL);
        assertThat(entry(last.getWinnerEntryId()).getFinalRank()).isEqualTo(1);
        assertThat(f.player().nickname()).isEqualTo(users.findById(entry(last.getWinnerEntryId()).getUserId()).orElseThrow().getNickname());
        bothMasked(f.match());

        // 다음 날 혼자만 신청 → 열리지 않음 (CANCELLED). 다시 보기는 앞의 끝난 대회 그대로
        String day = nextDay();
        User alone = adult("pf5_alone", "혼자");
        clock.setKst(day + "T10:00:00");
        leagueService.enter(alone);
        Long cancelled = leagueService.today(alone).leagueId();
        clock.setKst(day + "T21:00:00");
        leagueService.sweep();
        assertThat(leagues.findById(cancelled).orElseThrow().getStatus()).isEqualTo(DuelLeague.CANCELLED);
        service.forget();
        assertThat(service.latest().orElseThrow().league().leagueId()).isEqualTo(l.getId());
        assertThat(service.finalOf(leagues.findById(cancelled).orElseThrow())).isEmpty();
    }

    @Test
    @DisplayName("기억해 둔 답: 60초 안에는 새 대회가 끝나도 앞의 답 (forget 하면 새 답)")
    void memo() {
        DuelLeague a = play(people("pfm_a", 2));
        assertThat(service.latest().orElseThrow().league().leagueId()).isEqualTo(a.getId());
        DuelLeague b = play(people("pfm_b", 2));
        assertThat(service.latest().orElseThrow().league().leagueId()).isEqualTo(a.getId());
        service.forget();
        assertThat(service.latest().orElseThrow().league().leagueId()).isEqualTo(b.getId());
    }

    @Test
    @DisplayName("스위치: DUEL_PUBLIC_FINAL_ENABLED 가 꺼지면(또는 대회 · 듀얼이 꺼지면) API 빈이 없다 (404). 기본은 켬")
    void switches() {
        ApplicationContextRunner runner = new ApplicationContextRunner()
                .withBean(DuelPublicFinalService.class, () -> Mockito.mock(DuelPublicFinalService.class))
                .withBean(UserIdentity.class, () -> Mockito.mock(UserIdentity.class))
                .withUserConfiguration(DuelPublicFinalController.class);
        runner.withPropertyValues("tamagotchi.duel.enabled=true", "tamagotchi.duel.league-enabled=true")
                .run(c -> assertThat(c).hasSingleBean(DuelPublicFinalController.class));
        runner.withPropertyValues("tamagotchi.duel.enabled=true", "tamagotchi.duel.league-enabled=true", "tamagotchi.duel.public-final-enabled=false")
                .run(c -> assertThat(c).doesNotHaveBean(DuelPublicFinalController.class));
        runner.withPropertyValues("tamagotchi.duel.enabled=true", "tamagotchi.duel.league-enabled=false")
                .run(c -> assertThat(c).doesNotHaveBean(DuelPublicFinalController.class));
        runner.withPropertyValues("tamagotchi.duel.enabled=false", "tamagotchi.duel.league-enabled=true")
                .run(c -> assertThat(c).doesNotHaveBean(DuelPublicFinalController.class));
    }
}
