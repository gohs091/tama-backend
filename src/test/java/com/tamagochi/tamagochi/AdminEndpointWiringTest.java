package com.tamagochi.tamagochi;

import com.tamagochi.tamagochi.domain.invasion.InvasionRules;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
import com.tamagochi.tamagochi.service.invasion.InvasionService;
import com.tamagochi.tamagochi.service.user.UserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 관리자 키 설정 여부에 따라 관리자 엔드포인트가 만들어지는지, 로그인 토큰 검사와 따로 동작하는지 앱 전체로 확인한다.
 * 침공을 끈 상태(운영 기본값)로도 서버가 뜨는지도 여기서 본다: 스프링 문맥을 새로 만들지 않으려고 관리자 키 문맥에 얹었다
 * (테스트 문맥은 32개까지만 살아 있다. 하나 더 생기면 가장 오래 안 쓴 문맥이 닫히면서 같이 쓰는 메모리 DB 를 통째로 비워 엉뚱한 테스트가 깨진다)
 */
class AdminEndpointWiringTest {

    private static final String BODY = "{\"tossUserId\":\"toss_x\"}";

    @Nested
    @SpringBootTest(properties = {"tamagotchi.admin.key=wiring-test-key", "tamagotchi.invasion.enabled=false"})
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    @DisplayName("관리자 키를 설정한 경우")
    class WithKey {
        @Autowired MockMvc mvc;
        @Autowired ApplicationContext context;
        @Autowired UserService userService;
        @Autowired AuthTokenService tokens;

        @Test
        @DisplayName("침공이 꺼져 있으면(운영 기본값) 규칙 표도 읽지 않고 /api/invasion/** 는 404")
        void invasionOff() throws Exception {
            assertThat(context.getBeanNamesForType(InvasionService.class)).isEmpty();
            assertThat(context.getBeanNamesForType(InvasionRules.class)).isEmpty();
            User u = userService.createUser("toss_inv_off_" + System.nanoTime(), "꺼짐");
            mvc.perform(get("/api/invasion/" + u.getTossUserId()).header("Authorization", "Bearer " + tokens.issue(u.getTossUserId())))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("엔드포인트가 있고, 로그인 토큰이 아니라 관리자 키로 보호된다 (키가 없으면 401이 아니라 403)")
        void protectedByAdminKey() throws Exception {
            mvc.perform(post("/api/admin/promotion/test-grant").contentType(MediaType.APPLICATION_JSON).content(BODY))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/api/admin/promotion/test-grant").header("X-Admin-Key", "wrong")
                            .contentType(MediaType.APPLICATION_JSON).content(BODY))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("관리자 키가 맞아도 TEST_ 코드가 아니면(여기선 코드 없음) 거절한다")
        void rejectedWithoutTestCode() throws Exception {
            mvc.perform(post("/api/admin/promotion/test-grant").header("X-Admin-Key", "wiring-test-key")
                            .contentType(MediaType.APPLICATION_JSON).content(BODY))
                    .andExpect(status().isBadRequest());
        }
    }

    @Nested
    @SpringBootTest
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    @DisplayName("관리자 키를 설정하지 않은 경우")
    class WithoutKey {
        @Autowired MockMvc mvc;

        @Test
        @DisplayName("엔드포인트가 만들어지지 않는다 (404)")
        void endpointDoesNotExist() throws Exception {
            mvc.perform(post("/api/admin/promotion/test-grant").header("X-Admin-Key", "anything")
                            .contentType(MediaType.APPLICATION_JSON).content(BODY))
                    .andExpect(status().isNotFound());
        }
    }
}
