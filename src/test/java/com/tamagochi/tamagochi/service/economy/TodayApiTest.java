package com.tamagochi.tamagochi.service.economy;

import com.tamagochi.tamagochi.repository.point.PointWalletRepository;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** /api/today: 모양, 조회는 아무것도 주거나 쓰지 않는다, 도장 · 받기, 본인만 */
class TodayApiTest extends TodayTestBase {

    @Autowired MockMvc mvc;
    @Autowired AuthTokenService tokens;
    @Autowired PointWalletRepository wallets;

    private String toss;
    private String bearer;

    @BeforeEach
    void setUp() {
        toss = user.getTossUserId();
        bearer = "Bearer " + tokens.issue(toss);
    }

    private ResultActions getToday() throws Exception {
        return mvc.perform(get("/api/today").param("tossUserId", toss).header("Authorization", bearer));
    }

    private ResultActions postJson(String path) throws Exception {
        return mvc.perform(post(path).header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                .content("{\"tossUserId\":\"" + toss + "\"}"));
    }

    @Test
    void 조회는_모양을_돌려주고_아무것도_주지_않고_표에_쓰지_않는다() throws Exception {
        int before = ink();
        var visitBefore = wallets.findByUserId(user.getId()).orElseThrow().getVisitRewardAt();
        getToday().andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value("2026-12-02"))
                .andExpect(jsonPath("$.balance").value(before))
                .andExpect(jsonPath("$.granted").value(0))
                .andExpect(jsonPath("$.claimable").value(1))
                .andExpect(jsonPath("$.attendance.enabled").value(true))
                .andExpect(jsonPath("$.attendance.stampedToday").value(false))
                .andExpect(jsonPath("$.attendance.filled").value(0))
                .andExpect(jsonPath("$.attendance.nextSlot").value(1))
                .andExpect(jsonPath("$.attendance.streak").value(0))
                .andExpect(jsonPath("$.attendance.today.ink").value(50))
                .andExpect(jsonPath("$.attendance.today.bonus").value(0))
                .andExpect(jsonPath("$.attendance.today.total").value(50))
                .andExpect(jsonPath("$.attendance.slots", hasSize(7)))
                .andExpect(jsonPath("$.attendance.slots[6].slot").value(7))
                .andExpect(jsonPath("$.attendance.slots[6].ink").value(200))
                .andExpect(jsonPath("$.attendance.slots[6].big").value(true))
                .andExpect(jsonPath("$.attendance.slots[6].stamped").value(false))
                .andExpect(jsonPath("$.attendance.slots[6].extra").value(nullValue()))
                .andExpect(jsonPath("$.attendance.streakBonus.perDay").value(10))
                .andExpect(jsonPath("$.attendance.streakBonus.max").value(30))
                .andExpect(jsonPath("$.visit.amount").value(100))
                .andExpect(jsonPath("$.visit.nextInSeconds").value(0))
                .andExpect(jsonPath("$.quests.enabled").value(true))
                .andExpect(jsonPath("$.quests.daily", hasSize(5)))
                .andExpect(jsonPath("$.quests.daily[0].id").value("d-hunt-30"))
                .andExpect(jsonPath("$.quests.daily[0].emoji").value("🐾"))
                .andExpect(jsonPath("$.quests.daily[0].count").value(0))
                .andExpect(jsonPath("$.quests.daily[0].need").value(30))
                .andExpect(jsonPath("$.quests.daily[0].ink").value(30))
                .andExpect(jsonPath("$.quests.daily[0].done").value(false))
                .andExpect(jsonPath("$.quests.daily[0].claimed").value(false))
                .andExpect(jsonPath("$.quests.daily[0].go").value("plaza"))
                .andExpect(jsonPath("$.quests.daily[4].go").value(nullValue()))
                .andExpect(jsonPath("$.quests.weekly", hasSize(3)))
                .andExpect(jsonPath("$.quests.dailyResetInSeconds").value(12 * 3600))   // 12:00 KST → 자정까지
                .andExpect(jsonPath("$.quests.weeklyResetInSeconds").value(4 * 86400 + 12 * 3600))   // 수요일 12:00 → 월요일 0시
                .andExpect(jsonPath("$.play.hunts").value(0))
                .andExpect(jsonPath("$.play.huntLightLeft").value(0))   // 사냥 · 스파링은 지금 동작 (기본 설정)
                .andExpect(jsonPath("$.play.huntInk").value(5))   // 잉크 주머니에 넣는 양
                .andExpect(jsonPath("$.play.painterDoubleLeft").value(0))
                .andExpect(jsonPath("$.play.spars").value(0))
                .andExpect(jsonPath("$.play.sparLightLeft").value(0))
                .andExpect(jsonPath("$.play.sparLightCost").value(10));

        assertThat(ink()).isEqualTo(before);
        assertThat(wallets.findByUserId(user.getId()).orElseThrow().getVisitRewardAt()).isEqualTo(visitBefore);   // 접속 보상을 받지 않았다
        assertThat(dailyPlayRepository.findByUserIdAndPlayDate(user.getId(), LocalDate.parse("2026-12-02"))).isEmpty();
        assertThat(stampRepository.findFirstByUserIdOrderByStampDateDesc(user.getId())).isEmpty();
        assertThat(claimRepository.findByUserIdAndPeriodIn(user.getId(), java.util.List.of("2026-12-02", "2026-11-30"))).isEmpty();
    }

    @Test
    void 화가_회원의_접속_보상은_200으로_보인다() throws Exception {
        when(membershipService.isPainter(user.getId())).thenReturn(true);
        getToday().andExpect(jsonPath("$.visit.amount").value(200)).andExpect(jsonPath("$.play.painterDoubleLeft").value(-1));
    }

    @Test
    void 도장을_찍으면_받은_잉크와_새_상태를_돌려주고_두_번째는_거절한다() throws Exception {
        int before = ink();
        postJson("/api/today/attend").andExpect(status().isOk())
                .andExpect(jsonPath("$.granted").value(50))
                .andExpect(jsonPath("$.balance").value(before + 50))
                .andExpect(jsonPath("$.claimable").value(0))
                .andExpect(jsonPath("$.attendance.stampedToday").value(true))
                .andExpect(jsonPath("$.attendance.nextSlot").value(nullValue()))
                .andExpect(jsonPath("$.attendance.filled").value(1))
                .andExpect(jsonPath("$.attendance.streak").value(1))
                .andExpect(jsonPath("$.attendance.today.total").value(50))
                .andExpect(jsonPath("$.attendance.slots[0].stamped").value(true))
                .andExpect(jsonPath("$.attendance.slots[1].stamped").value(false));

        postJson("/api/today/attend").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ALREADY_STAMPED"))
                .andExpect(jsonPath("$.message").value("오늘은 이미 찍었어요."));
        assertThat(ink() - before).isEqualTo(50);
        assertThat(transactionsStartingWith("attend-" + user.getId() + "-")).isEqualTo(1);
    }

    @Test
    void 끝낸_퀘스트를_받는다() throws Exception {
        played("2026-12-02", 30, 0, 0);
        getToday().andExpect(jsonPath("$.claimable").value(2))   // 도장 1 + 사냥 30
                .andExpect(jsonPath("$.quests.daily[0].done").value(true))
                .andExpect(jsonPath("$.play.hunts").value(30));
        postJson("/api/today/quests/d-spar-3/claim").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("QUEST_NOT_DONE"));
        postJson("/api/today/quests/d-hunt-30/claim").andExpect(status().isOk())
                .andExpect(jsonPath("$.granted").value(30))
                .andExpect(jsonPath("$.claimable").value(1))
                .andExpect(jsonPath("$.quests.daily[0].claimed").value(true));
        postJson("/api/today/quests/d-hunt-30/claim").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("QUEST_ALREADY_CLAIMED"));
        postJson("/api/today/quests/d-nope/claim").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("없는 퀘스트예요."));
        assertThat(transactionsStartingWith("quest-" + user.getId() + "-")).isEqualTo(1);
    }

    @Test
    void 남의_아이디로는_볼_수도_받을_수도_없다() throws Exception {
        mvc.perform(get("/api/today").param("tossUserId", "toss_someone_else").header("Authorization", bearer))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/today/attend").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tossUserId\":\"toss_someone_else\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/today").param("tossUserId", toss)).andExpect(status().isUnauthorized());
        assertThat(stampRepository.findFirstByUserIdOrderByStampDateDesc(user.getId())).isEmpty();
    }
}
