package com.tamagochi.tamagochi.service.duel;

import com.tamagochi.tamagochi.TowerLunchTestSupport;
import com.tamagochi.tamagochi.controller.duel.DuelBagController;
import com.tamagochi.tamagochi.controller.duel.DuelController;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.duel.DuelBagRepository;
import com.tamagochi.tamagochi.repository.duel.DuelResultRepository;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 스위치가 꺼진 앱(로컬 · 테스트의 기본 설정): 듀얼 빈이 없고 /api/duel/** 는 404. 새 표 둘은 빈 채로 생긴다.
 * 기본 설정의 앱을 쓰므로(TowerLunchTestSupport 와 같은 앱) tamagotchi.duel.* 를 따로 넣지 않는다.
 */
class DuelOffTest extends TowerLunchTestSupport {

    @Autowired ApplicationContext context;
    @Autowired MockMvc mvc;
    @Autowired AuthTokenService tokens;
    @Autowired DuelBagRepository bags;
    @Autowired DuelResultRepository results;

    @Test
    @DisplayName("꺼져 있으면 듀얼 빈이 없다 (표는 엔티티라 있다)")
    void noBeans() {
        assertThat(context.getBeanNamesForType(DuelController.class)).isEmpty();
        assertThat(context.getBeanNamesForType(DuelBagController.class)).isEmpty();
        assertThat(context.getBeanNamesForType(DuelProfileService.class)).isEmpty();
        assertThat(context.getBeanNamesForType(DuelBagService.class)).isEmpty();
        assertThat(context.getBeanNamesForType(DuelResultRecorder.class)).isEmpty();
        assertThat(context.getBeanNamesForType(DuelMatchService.class)).isEmpty();
        assertThat(context.getBeanNamesForType(DuelMatchBook.class)).isEmpty();
        assertThat(context.getBeanNamesForType(com.tamagochi.tamagochi.controller.duel.DuelMatchController.class)).isEmpty();
        assertThat(context.getBeanNamesForType(com.tamagochi.tamagochi.service.plaza.PlazaDuelRunner.class)).isEmpty();   // 1대1 스위치가 켜져 있어도 듀얼이 꺼지면 없다
        assertThat(context.getBeanNamesForType(DuelLeagueService.class)).isEmpty();   // 대회도 (밤 9시 점검이 돌지 않는다)
        assertThat(context.getBeanNamesForType(com.tamagochi.tamagochi.controller.duel.DuelLeagueController.class)).isEmpty();
        assertThat(context.getBeanNamesForType(com.tamagochi.tamagochi.controller.duel.DuelPublicFinalController.class)).isEmpty();   // 지난 결승 다시 보기도 (스위치는 기본 켬이어도)
        assertThat(context.getBeanNamesForType(DuelPublicFinalService.class)).isEmpty();
        assertThat(context.getBeanNamesForType(com.tamagochi.tamagochi.service.draft.DraftService.class)).isEmpty();   // 오늘의 드래프트도 (스위치는 로컬 기본 켬이어도)
        assertThat(context.getBeanNamesForType(com.tamagochi.tamagochi.controller.draft.DraftController.class)).isEmpty();
        assertThat(bags).isNotNull();
        assertThat(results).isNotNull();
    }

    @Test
    @DisplayName("꺼져 있으면 /api/duel/** 는 404 (토큰이 있어도)")
    void notFound() throws Exception {
        User u = userService.createUser("toss_duel_off_" + System.nanoTime(), "꺼짐");
        String bearer = "Bearer " + tokens.issue(u.getTossUserId());
        mvc.perform(get("/api/duel/me/" + u.getTossUserId()).header("Authorization", bearer)).andExpect(status().isNotFound());
        mvc.perform(get("/api/duel/bag/" + u.getTossUserId()).header("Authorization", bearer)).andExpect(status().isNotFound());
        mvc.perform(get("/api/duel/match/1/" + u.getTossUserId()).header("Authorization", bearer)).andExpect(status().isNotFound());
        mvc.perform(get("/api/duel/league/today/" + u.getTossUserId()).header("Authorization", bearer)).andExpect(status().isNotFound());
        mvc.perform(get("/api/duel/league/final/latest/" + u.getTossUserId()).header("Authorization", bearer)).andExpect(status().isNotFound());
        mvc.perform(get("/api/duel/draft/today/" + u.getTossUserId()).header("Authorization", bearer)).andExpect(status().isNotFound());
        mvc.perform(put("/api/duel/bag").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                .content("{\"tossUserId\":\"" + u.getTossUserId() + "\",\"pockets\":[null,null,null,null,null]}"))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/duel/result").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                .content("{\"tossUserId\":\"" + u.getTossUserId() + "\",\"won\":true}"))
                .andExpect(status().isNotFound());
    }
}
