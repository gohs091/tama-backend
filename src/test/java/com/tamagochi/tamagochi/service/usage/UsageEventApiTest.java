package com.tamagochi.tamagochi.service.usage;

import com.tamagochi.tamagochi.domain.usage.UsageEvent;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.usage.UsageEventRepository;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
import com.tamagochi.tamagochi.service.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UsageEventApiTest {

    private static final String GOOD = "{\"name\":\"app_open\",\"at\":1766563200000}";

    @Autowired MockMvc mvc;
    @Autowired AuthTokenService tokens;
    @Autowired UserService userService;
    @Autowired UsageEventRepository events;

    private User user;

    @BeforeEach
    void setUp() {
        String key = "store_usage_" + System.nanoTime();
        user = userService.createUser(key, key);
    }

    private ResultActions send(User who, String body) throws Exception {
        return mvc.perform(post("/api/usage-events").header("Authorization", "Bearer " + tokens.issue(who.getTossUserId()))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String batch(List<String> items) {
        return "{\"events\":[" + String.join(",", items) + "]}";
    }

    private static String withProps(int length) {
        return "{\"name\":\"round_end\",\"at\":1766563200000,\"props\":{\"k\":\"" + "가".repeat(length - 8) + "\"}}";
    }

    @Test
    @DisplayName("스토어 사용자의 기록을 이름 · props · 기기 시각 · 받은 시각과 함께 저장하고 204")
    void stores() throws Exception {
        long before = System.currentTimeMillis();
        send(user, batch(List.of(
                "{\"name\":\"round_end\",\"at\":1766563200000,\"props\":{\"round\":12,\"won\":true,\"why\":\"끝\"}}", GOOD)))
                .andExpect(status().isNoContent()).andExpect(content().string(""));

        List<UsageEvent> rows = events.findByUserIdOrderByIdAsc(user.getId());
        assertThat(rows).extracting(UsageEvent::getName).containsExactly("round_end", "app_open");
        assertThat(rows.get(0).getProps()).isEqualTo("{\"round\":12,\"won\":true,\"why\":\"끝\"}");
        assertThat(rows.get(1).getProps()).isNull();
        assertThat(rows).allSatisfy(row -> {
            assertThat(row.getDeviceAt()).isEqualTo(1766563200000L);
            assertThat(row.getReceivedAt()).isBetween(before, System.currentTimeMillis());
        });
    }

    @Test
    @DisplayName("토스 사용자도 받고, 50개 · props 1,000자까지는 저장된다")
    void acceptsLimits() throws Exception {
        String key = "toss_usage_" + System.nanoTime();
        User toss = userService.createUser(key, key);
        send(toss, batch(Collections.nCopies(50, withProps(1000)))).andExpect(status().isNoContent());
        assertThat(events.findByUserIdOrderByIdAsc(toss.getId())).hasSize(50)
                .allSatisfy(row -> assertThat(row.getProps()).hasSize(1000));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"at\":1766563200000}",
            "{\"name\":\"\",\"at\":1766563200000}",
            "{\"name\":\"App_open\",\"at\":1766563200000}",
            "{\"name\":\"app-open\",\"at\":1766563200000}",
            "{\"name\":\"app_open\\n\",\"at\":1766563200000}",
            "{\"name\":\"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\",\"at\":1766563200000}",
            "{\"name\":\"app_open\"}",
            "{\"name\":\"app_open\",\"at\":\"1766563200000\"}",
            "{\"name\":\"app_open\",\"at\":1766563200000,\"props\":[1]}",
            "{\"name\":\"app_open\",\"at\":1766563200000,\"props\":{\"a\":{\"b\":1}}}",
            "{\"name\":\"app_open\",\"at\":1766563200000,\"props\":{\"a\":null}}",
    })
    @DisplayName("규칙을 어긴 항목이 하나라도 있으면 400 이고 함께 온 바른 기록도 저장하지 않는다")
    void rejectsWholeBatch(String bad) throws Exception {
        send(user, batch(List.of(GOOD, bad))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").isNotEmpty());
        assertThat(events.findByUserIdOrderByIdAsc(user.getId())).isEmpty();
    }

    @Test
    @DisplayName("0개 · 51개 · props 1,001자 · events 가 없는 요청은 400")
    void rejectsSizes() throws Exception {
        send(user, batch(List.of())).andExpect(status().isBadRequest());
        send(user, batch(Collections.nCopies(51, GOOD))).andExpect(status().isBadRequest());
        send(user, batch(List.of(GOOD, withProps(1001)))).andExpect(status().isBadRequest());
        send(user, "{}").andExpect(status().isBadRequest());
        send(user, "").andExpect(status().isBadRequest());
        assertThat(events.findByUserIdOrderByIdAsc(user.getId())).isEmpty();
    }

    @Test
    @DisplayName("로그인 토큰이 없으면 401")
    void needsLogin() throws Exception {
        mvc.perform(post("/api/usage-events").contentType(MediaType.APPLICATION_JSON).content(batch(List.of(GOOD))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("1분에 20번까지 받고 21번째는 429, 다른 사용자는 그대로 보낼 수 있다")
    void limitsCalls() throws Exception {
        for (int i = 0; i < 20; i++) send(user, batch(List.of(GOOD))).andExpect(status().isNoContent());
        send(user, batch(List.of(GOOD))).andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.message").isNotEmpty());
        assertThat(events.findByUserIdOrderByIdAsc(user.getId())).hasSize(20);

        String key = "store_usage_other_" + System.nanoTime();
        send(userService.createUser(key, key), batch(List.of(GOOD))).andExpect(status().isNoContent());
    }
}
