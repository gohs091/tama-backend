package com.tamagochi.tamagochi.service.economy;

import com.tamagochi.tamagochi.domain.economy.EconomyRules;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.economy.AttendanceStampRepository;
import com.tamagochi.tamagochi.repository.economy.QuestClaimRepository;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
import com.tamagochi.tamagochi.service.point.PointService;
import com.tamagochi.tamagochi.service.user.UserService;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 스위치가 꺼져 있을 때: 둘 다 꺼지면 API 가 없고, 하나만 꺼지면 그쪽은 비어 보이고 POST 는 거절한다 */
class TodayOffTest {

    @Test
    void 꺼져_있으면_도장도_퀘스트도_거절하고_아무것도_건드리지_않는다() {
        AttendanceStampRepository stamps = mock(AttendanceStampRepository.class);
        QuestClaimRepository claims = mock(QuestClaimRepository.class);
        PointService points = mock(PointService.class);
        Clock clock = new EconomyTestClock();
        AttendanceService attendance = new AttendanceService(stamps, points, EconomyRules.legacy(), clock);
        InkQuestService quests = new InkQuestService(claims, mock(DailyPlayService.class), attendance, points, EconomyRules.legacy(), clock);
        User user = mock(User.class);

        assertThatThrownBy(() -> attendance.stamp(user)).isInstanceOf(CodedException.class).extracting("code").isEqualTo("ATTENDANCE_OFF");
        assertThatThrownBy(() -> quests.claim(user, "d-hunt-30")).isInstanceOf(CodedException.class).extracting("code").isEqualTo("QUEST_OFF");
        verifyNoInteractions(stamps, claims, points);
    }

    /** 기본 설정(운영에 배포만 했을 때): /api/today 가 없다 → 앱은 버튼을 그리지 않는다 */
    @Nested
    @SpringBootTest
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    class BothOff {
        @MockitoBean StringRedisTemplate redisTemplate;
        @Autowired MockMvc mvc;
        @Autowired AuthTokenService tokens;
        @Autowired UserService userService;

        @Test
        void API_가_없다() throws Exception {
            String toss = userService.createUser("toss_today_off_" + System.nanoTime(), "꺼짐").getTossUserId();
            String bearer = "Bearer " + tokens.issue(toss);
            mvc.perform(get("/api/today").param("tossUserId", toss).header("Authorization", bearer)).andExpect(status().isNotFound());
            mvc.perform(post("/api/today/attend").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"tossUserId\":\"" + toss + "\"}")).andExpect(status().isNotFound());
        }
    }

    /** 퀘스트만 켰을 때: API 는 있고 출석 덩어리는 비어 있다 */
    @Nested
    @SpringBootTest(properties = "economy.quest.enabled=true")
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    class QuestOnly {
        @MockitoBean StringRedisTemplate redisTemplate;
        @Autowired MockMvc mvc;
        @Autowired AuthTokenService tokens;
        @Autowired UserService userService;

        @Test
        void 출석은_비어_보이고_도장은_ATTENDANCE_OFF() throws Exception {
            String toss = userService.createUser("toss_today_q_" + System.nanoTime(), "퀘스트만").getTossUserId();
            String bearer = "Bearer " + tokens.issue(toss);
            mvc.perform(get("/api/today").param("tossUserId", toss).header("Authorization", bearer)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.attendance.enabled").value(false))
                    .andExpect(jsonPath("$.attendance.stampedToday").value(false))
                    .andExpect(jsonPath("$.attendance.nextSlot").value(nullValue()))
                    .andExpect(jsonPath("$.attendance.today").value(nullValue()))
                    .andExpect(jsonPath("$.attendance.slots", hasSize(0)))
                    .andExpect(jsonPath("$.claimable").value(0))
                    .andExpect(jsonPath("$.quests.enabled").value(true))
                    .andExpect(jsonPath("$.quests.daily", hasSize(5)));
            mvc.perform(post("/api/today/attend").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"tossUserId\":\"" + toss + "\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("ATTENDANCE_OFF"));
        }
    }
}
