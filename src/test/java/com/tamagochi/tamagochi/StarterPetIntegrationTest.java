package com.tamagochi.tamagochi;

import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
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
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDateTime;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 스타팅 끄적이: 알을 스타팅으로 정하고 → 붉은 잉크 없이 깨우고 → 다시 불러도 어느 아이인지와 기술이 온다. 그림 생성은 거절한다 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class StarterPetIntegrationTest {

    @MockitoBean
    @SuppressWarnings("unused")
    StringRedisTemplate redisTemplate;

    @Autowired MockMvc mvc;
    @Autowired AuthTokenService tokens;
    @Autowired UserService userService;
    @Autowired TamagotchiRepository tamagotchiRepository;

    private String userId;
    private String bearer;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenReturn(true);

        userId = "toss_starter_" + System.nanoTime();
        User user = userService.createUser(userId, "it");
        // 두 번째 알 (한 번 깨운 적이 있다): 그리는 끄적이라면 붉은 잉크가 드는 알이다
        tamagotchiRepository.save(Tamagotchi.builder()
                .user(user).name("끄적이").evolutionStage(EvolutionStage.EGG).hatchCount(1).eggSince(LocalDateTime.now())
                .hunger(50).strength(50).build());
        bearer = "Bearer " + tokens.issue(userId);
    }

    private ResultActions call(String path, String body) throws Exception {
        return mvc.perform(post(path).header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String me(String more) {
        return "{\"tossUserId\":\"" + userId + "\"" + more + "}";
    }

    @Test
    @DisplayName("정하기 → 무료로 깨우기 → 다시 불러도 starterId · 기술이 온다. 깨어난 뒤에는 바꾸지 못하고, 그림 생성은 409")
    void adoptHatchAndRead() throws Exception {
        call("/api/tamagotchi/starter", me(",\"starterId\":\"dragon\"")).andExpect(status().is4xxClientError());

        call("/api/tamagotchi/starter", me(",\"starterId\":\"rabbit\""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.starterId").value("rabbit"))
                .andExpect(jsonPath("$.evolutionStage").value("EGG"))
                .andExpect(jsonPath("$.hatchFree").value(true))
                .andExpect(jsonPath("$.hatchFreeBy").value("STARTER"));

        // 붉은 잉크가 없어도 깨어난다 (앱은 redInk=true 로 보낸다)
        call("/api/tamagotchi/hatch", me(",\"idempotencyKey\":\"k1\",\"redInk\":true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.evolutionStage").value("BABY"))
                .andExpect(jsonPath("$.starterId").value("rabbit"))
                .andExpect(jsonPath("$.skill.name").value("깡총 하트"));

        mvc.perform(get("/api/tamagotchi/" + userId).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.starterId").value("rabbit"))
                .andExpect(jsonPath("$.sketchImageUrl").doesNotExist());

        call("/api/tamagotchi/starter", me(",\"starterId\":\"tiger\"")).andExpect(status().is4xxClientError());

        call("/api/character/generate", me(",\"imageBase64\":\"AAAA\",\"faction\":\"dragons-roar\"")).andExpect(status().isConflict());
        call("/api/character/generate-evolved", me(",\"imageBase64\":\"AAAA\",\"stage\":\"child\"")).andExpect(status().isConflict());
    }
}
