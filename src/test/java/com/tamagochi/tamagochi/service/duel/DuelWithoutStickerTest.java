package com.tamagochi.tamagochi.service.duel;

import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
import com.tamagochi.tamagochi.service.user.UserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 듀얼만 켜고 스티커는 꺼진 앱 (운영에서 스티커를 아직 켜지 않은 때): 프로필 · 결과는 있고 가방만 404.
 * 사람끼리(광장 1대1 · 매일 대회)도 끈다 (운영 기본): 광장에 듀얼이 붙지 않고 판 보기 · 대회가 404, 밤 9시 점검도 없다. 스프링 문맥을 늘리지 않으려고 이 앱에서 함께 본다.
 */
@SpringBootTest(properties = {"tamagotchi.duel.enabled=true", "tamagotchi.duel.friendly-enabled=false", "tamagotchi.duel.league-enabled=false"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DuelWithoutStickerTest {

    @MockitoBean @SuppressWarnings("unused") StringRedisTemplate redisTemplate;

    @Autowired ApplicationContext context;
    @Autowired MockMvc mvc;
    @Autowired AuthTokenService tokens;
    @Autowired UserService userService;
    @Autowired com.tamagochi.tamagochi.repository.duel.DuelMatchRepository matches;

    @Test
    @DisplayName("스티커가 꺼져 있으면 가방 API 만 없다 (404), 프로필은 200, 결과는 204")
    void bagNeedsStickers() throws Exception {
        assertThat(context.getBeanNamesForType(DuelBagService.class)).isEmpty();
        assertThat(context.getBeanNamesForType(DuelProfileService.class)).hasSize(1);
        User u = userService.createUser("toss_duel_nostk_" + System.nanoTime(), "듀얼");
        String bearer = "Bearer " + tokens.issue(u.getTossUserId());
        mvc.perform(get("/api/duel/me/" + u.getTossUserId()).header("Authorization", bearer)).andExpect(status().isOk())
                .andExpect(jsonPath("$.why").value("NO_PET"));
        mvc.perform(post("/api/duel/result").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                .content("{\"tossUserId\":\"" + u.getTossUserId() + "\",\"won\":true}")).andExpect(status().isNoContent());
        mvc.perform(get("/api/duel/bag/" + u.getTossUserId()).header("Authorization", bearer)).andExpect(status().isNotFound());
        mvc.perform(put("/api/duel/bag").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                .content("{\"tossUserId\":\"" + u.getTossUserId() + "\",\"pockets\":[null,null,null,null,null]}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("사람끼리가 꺼져 있으면 광장 1대1 · 대회 · 판 보기 빈이 없고 /api/duel/match · /api/duel/league 는 404 (표는 있다)")
    void pvpOff() throws Exception {
        assertThat(context.getBeanNamesForType(com.tamagochi.tamagochi.service.plaza.PlazaDuelRunner.class)).isEmpty();
        assertThat(context.getBeanNamesForType(com.tamagochi.tamagochi.controller.duel.DuelMatchController.class)).isEmpty();
        assertThat(context.getBeanNamesForType(DuelLeagueService.class)).isEmpty();
        assertThat(context.getBeanNamesForType(DuelMatchService.class)).hasSize(1);
        User u = userService.createUser("toss_duel_pvpoff_" + System.nanoTime(), "꺼짐");
        String bearer = "Bearer " + tokens.issue(u.getTossUserId());
        com.tamagochi.tamagochi.domain.duel.DuelMatch m = matches.save(new com.tamagochi.tamagochi.domain.duel.DuelMatch("FRIENDLY", u.getId(), u.getId(),
                null, null, 1, "40", "{}", "{}", 0, 1, 1, 0, null, java.time.LocalDateTime.now()));
        mvc.perform(get("/api/duel/match/" + m.getId() + "/" + u.getTossUserId()).header("Authorization", bearer)).andExpect(status().isNotFound());
        mvc.perform(get("/api/duel/league/today/" + u.getTossUserId()).header("Authorization", bearer)).andExpect(status().isNotFound());
    }
}
