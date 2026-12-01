package com.tamagochi.tamagochi.service.duel;

import com.tamagochi.tamagochi.controller.duel.DuelMatchController;
import com.tamagochi.tamagochi.domain.duel.DuelMatch;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.duel.DuelMatchRepository;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
import com.tamagochi.tamagochi.service.plaza.PlazaDuelRunner;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 듀얼은 켜고 사람끼리(1대1 · 대회)는 끈 앱 (운영 기본): 광장에 듀얼이 붙지 않고 판 보기도 404.
 */
@TestPropertySource(properties = {"tamagotchi.duel.friendly-enabled=false", "tamagotchi.duel.league-enabled=false"})
class DuelPvpOffTest extends DuelPvpTestSupport {

    @Autowired ApplicationContext context;
    @Autowired MockMvc mvc;
    @Autowired AuthTokenService tokens;
    @Autowired DuelMatchRepository matches;

    @Test
    @DisplayName("꺼져 있으면 광장 1대1 · 판 보기 빈이 없고 /api/duel/match 는 404 (듀얼 1판 API 는 그대로)")
    void off() throws Exception {
        assertThat(context.getBeanNamesForType(PlazaDuelRunner.class)).isEmpty();
        assertThat(context.getBeanNamesForType(DuelMatchController.class)).isEmpty();
        assertThat(context.getBeanNamesForType(DuelMatchService.class)).hasSize(1);

        User u = adult("off", "꼬마");
        String bearer = "Bearer " + tokens.issue(u.getTossUserId());
        DuelMatch m = matches.save(new DuelMatch("FRIENDLY", u.getId(), u.getId(), null, null, 1, "40", "{}", "{}", 0, 1, 1, 0, null, LocalDateTime.now()));
        mvc.perform(get("/api/duel/match/" + m.getId() + "/" + u.getTossUserId()).header("Authorization", bearer)).andExpect(status().isNotFound());
        mvc.perform(get("/api/duel/me/" + u.getTossUserId()).header("Authorization", bearer)).andExpect(status().isOk());
    }
}
