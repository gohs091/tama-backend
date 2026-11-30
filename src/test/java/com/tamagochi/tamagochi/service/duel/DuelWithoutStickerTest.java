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

/** 듀얼만 켜고 스티커는 꺼진 앱 (운영에서 스티커를 아직 켜지 않은 때): 프로필 · 결과는 있고 가방만 404 */
@SpringBootTest(properties = {"tamagotchi.duel.enabled=true"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DuelWithoutStickerTest {

    @MockitoBean @SuppressWarnings("unused") StringRedisTemplate redisTemplate;

    @Autowired ApplicationContext context;
    @Autowired MockMvc mvc;
    @Autowired AuthTokenService tokens;
    @Autowired UserService userService;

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
}
