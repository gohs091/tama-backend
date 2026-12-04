package com.tamagochi.tamagochi.service.invasion;

import com.tamagochi.tamagochi.domain.invasion.InvasionRules;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 운영 기본값(침공 끔)으로도 서버가 뜨고, 침공 빈 · 주소가 없다 */
@SpringBootTest(properties = "tamagotchi.invasion.enabled=false")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class InvasionOffTest {

    @MockitoBean
    @SuppressWarnings("unused")
    StringRedisTemplate redisTemplate;

    @Autowired ApplicationContext context;
    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired AuthTokenService tokens;

    @Test
    @DisplayName("꺼져 있으면 규칙 표도 읽지 않고 /api/invasion/** 는 404")
    void off() throws Exception {
        assertThat(context.getBeanNamesForType(InvasionService.class)).isEmpty();
        assertThat(context.getBeanNamesForType(InvasionRules.class)).isEmpty();
        User u = userService.createUser("toss_inv_off_" + System.nanoTime(), "꺼짐");
        mvc.perform(get("/api/invasion/" + u.getTossUserId()).header("Authorization", "Bearer " + tokens.issue(u.getTossUserId())))
                .andExpect(status().isNotFound());
    }
}
