package com.tamagochi.tamagochi;

import com.tamagochi.tamagochi.domain.membership.PainterMembership;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.PetStatus;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.membership.PainterMembershipRepository;
import com.tamagochi.tamagochi.repository.point.PointWalletRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.repository.user.NicknameHistoryRepository;
import com.tamagochi.tamagochi.repository.user.UserRepository;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
import com.tamagochi.tamagochi.service.membership.PainterMembershipService;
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
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 탈퇴: 그림 · 닉네임 · 토스 계정과의 연결을 지우고, 결제 기록이 가리키는 유저 행과 지갑은 남긴다.
 * 같은 계정으로 다시 들어오면 새 유저로 시작한다. 자동 결제가 켜진 화가 회원 · 남의 계정은 거절한다.
 * (StarterPetIntegrationTest 와 같은 설정을 쓴다: 테스트 문맥을 새로 만들지 않는다)
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UserWithdrawalIntegrationTest {

    @MockitoBean
    @SuppressWarnings("unused")
    StringRedisTemplate redisTemplate;

    @Autowired MockMvc mvc;
    @Autowired AuthTokenService tokens;
    @Autowired UserService userService;
    @Autowired UserProfileService userProfileService;
    @Autowired UserRepository userRepository;
    @Autowired TamagotchiRepository tamagotchiRepository;
    @Autowired NicknameHistoryRepository nicknameHistoryRepository;
    @Autowired PointWalletRepository pointWalletRepository;
    @Autowired PainterMembershipRepository membershipRepository;

    private String userId;
    private String bearer;
    private User user;
    private Long petId;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenReturn(true);

        userId = "toss_withdraw_" + System.nanoTime();
        user = userProfileService.ensureProfile(userService.createUser(userId, userId));
        userProfileService.changeNickname(user, "지울이름");
        String publicId = java.util.UUID.randomUUID().toString().replace("-", "");   // 끄적이마다 달라야 한다 (0-9a-f 32자)
        petId = tamagotchiRepository.save(Tamagotchi.builder()
                .user(user).name("내끄적이").evolutionStage(EvolutionStage.BABY).hatchCount(1).eggSince(LocalDateTime.now())
                .hunger(50).strength(50).publicId(publicId)
                .babyImageKey("public/pets/" + publicId + "/baby.aaaaaaaa.png")
                .sketchImageKey("public/pets/" + publicId + "/sketch.bbbbbbbb.png")
                .babyImageBase64("data:image/png;base64,AAAA").build()).getId();
        bearer = "Bearer " + tokens.issue(userId);
    }

    private ResultActions withdraw(String tossUserId) throws Exception {
        return mvc.perform(post("/api/user/withdraw").header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON).content("{\"tossUserId\":\"" + tossUserId + "\"}"));
    }

    @Test
    @DisplayName("탈퇴하면 토스 계정과의 연결 · 닉네임 · 닉네임 기록 · 그림이 지워지고, 유저 번호 · 유저 코드 · 지갑은 남는다")
    void withdrawErasesIdentityAndDrawings() throws Exception {
        String code = user.getUserCode();
        assertThat(nicknameHistoryRepository.findByUserIdOrderByChangedAtDesc(user.getId())).isNotEmpty();

        withdraw(userId).andExpect(status().isOk()).andExpect(jsonPath("$.withdrawn").value(true));

        User gone = userRepository.findById(user.getId()).orElseThrow();
        assertThat(gone.isWithdrawn()).isTrue();
        assertThat(gone.getTossUserId()).startsWith(User.WITHDRAWN_PREFIX + user.getId() + "_").doesNotContain(userId);
        assertThat(gone.getNickname()).isEqualTo(User.WITHDRAWN_NICKNAME);
        assertThat(gone.isPushAgreed()).isFalse();
        assertThat(gone.getUserCode()).isEqualTo(code);
        assertThat(userRepository.findByTossUserId(userId)).isEmpty();
        assertThat(nicknameHistoryRepository.findByUserIdOrderByChangedAtDesc(user.getId())).isEmpty();
        assertThat(pointWalletRepository.findByUserId(user.getId())).isPresent();

        Tamagotchi pet = tamagotchiRepository.findById(petId).orElseThrow();
        assertThat(pet.getStatus()).isEqualTo(PetStatus.GONE);
        assertThat(pet.getName()).isNotEqualTo("내끄적이");
        assertThat(pet.getBabyImageKey()).isNull();
        assertThat(pet.getSketchImageKey()).isNull();
        assertThat(pet.getBabyImageBase64()).isNull();
        assertThat(tamagotchiRepository.findActiveByUserId(user.getId())).isEmpty();
    }

    @Test
    @DisplayName("탈퇴한 뒤에는 내 정보를 볼 수 없고, 같은 계정으로 다시 들어오면 새 유저 번호 · 새 코드로 처음부터 시작한다")
    void rejoinStartsFresh() throws Exception {
        withdraw(userId).andExpect(status().isOk());

        mvc.perform(get("/api/user/me/" + userId).header("Authorization", bearer)).andExpect(status().isBadRequest());
        withdraw(userId).andExpect(status().isBadRequest());   // 두 번 탈퇴할 수 없다

        mvc.perform(post("/api/user/join").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                .content("{\"tossUserId\":\"" + userId + "\",\"nickname\":\"" + userId + "\"}")).andExpect(status().isOk());
        User fresh = userRepository.findByTossUserId(userId).orElseThrow();
        assertThat(fresh.getId()).isNotEqualTo(user.getId());
        assertThat(fresh.isWithdrawn()).isFalse();
        assertThat(fresh.getUserCode()).isNotNull().isNotEqualTo(user.getUserCode());
        assertThat(tamagotchiRepository.findActiveByUserId(fresh.getId())).isEmpty();
        assertThat(pointWalletRepository.findByUserId(fresh.getId()).orElseThrow().getBalance()).isEqualTo(UserService.WELCOME_INK);
    }

    @Test
    @DisplayName("자동 결제가 켜진 화가 회원은 탈퇴할 수 없다 (먼저 토스에서 해지). 유저 · 그림은 그대로다")
    void refusedWhileSubscriptionRenews() throws Exception {
        LocalDateTime now = LocalDateTime.now();
        String sku = PainterMembershipService.PLANS.keySet().iterator().next();
        membershipRepository.save(PainterMembership.start(user.getId(), "order-withdraw-" + System.nanoTime(), sku, now, now.plusDays(7)));

        withdraw(userId).andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("자동 결제")));

        assertThat(userRepository.findByTossUserId(userId)).isPresent();
        assertThat(tamagotchiRepository.findById(petId).orElseThrow().getBabyImageKey()).isNotNull();
    }

    @Test
    @DisplayName("남의 계정은 탈퇴시킬 수 없다")
    void cannotWithdrawSomeoneElse() throws Exception {
        String other = "toss_withdraw_other_" + System.nanoTime();
        userService.createUser(other, other);

        withdraw(other).andExpect(status().isForbidden());

        assertThat(userRepository.findByTossUserId(other)).isPresent();
    }
}
