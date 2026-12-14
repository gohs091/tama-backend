package com.tamagochi.tamagochi;

import com.tamagochi.tamagochi.domain.owndoodle.EggSketch;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.owndoodle.EggSketchRepository;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
import com.tamagochi.tamagochi.service.user.UserProfileService;
import com.tamagochi.tamagochi.service.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 탈퇴하면 알 속 밑그림(egg_sketch: 그린 그림 또는 고른 사진)도 지운다 (2026-12-14: 약관은 바로 지운다고 하는데 남아 있었다).
 * 다른 사람의 알은 그대로다. UserWithdrawalIntegrationTest 와 같은 설정을 쓴다 (테스트 문맥을 새로 만들지 않는다).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UserWithdrawalEggSketchTest {

    @MockitoBean
    @SuppressWarnings("unused")
    StringRedisTemplate redisTemplate;

    @Autowired MockMvc mvc;
    @Autowired AuthTokenService tokens;
    @Autowired UserService userService;
    @Autowired UserProfileService userProfileService;
    @Autowired EggSketchRepository eggSketchRepository;

    private static final String SKETCH = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==";

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenReturn(true);
    }

    @Test
    @DisplayName("탈퇴하면 그 사람의 알 속 밑그림(사진 알 포함)이 지워지고, 다른 사람의 알은 남는다")
    void withdrawDeletesEggSketch() throws Exception {
        String userId = "toss_withdraw_egg_" + System.nanoTime();
        User user = userProfileService.ensureProfile(userService.createUser(userId, userId));
        String otherId = "toss_withdraw_egg_other_" + System.nanoTime();
        User other = userService.createUser(otherId, otherId);
        eggSketchRepository.save(EggSketch.of(user.getId(), SKETCH, SKETCH, EggSketch.PHOTO, LocalDateTime.now()));
        eggSketchRepository.save(EggSketch.of(other.getId(), SKETCH, SKETCH, LocalDateTime.now()));
        assertThat(eggSketchRepository.findByUserId(user.getId())).get().satisfies(e -> assertThat(e.isPhoto()).isTrue());

        mvc.perform(post("/api/user/withdraw").header("Authorization", "Bearer " + tokens.issue(userId))
                .contentType(MediaType.APPLICATION_JSON).content("{\"tossUserId\":\"" + userId + "\"}")).andExpect(status().isOk());

        assertThat(eggSketchRepository.findByUserId(user.getId())).isEmpty();
        assertThat(eggSketchRepository.findByUserId(other.getId())).isPresent();
    }
}
