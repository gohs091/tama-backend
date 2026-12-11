package com.tamagochi.tamagochi.service.point;

import com.tamagochi.tamagochi.domain.point.PointWallet;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.point.PointWalletRepository;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
import com.tamagochi.tamagochi.service.user.UserService;
import org.junit.jupiter.api.BeforeEach;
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

/** /api/point/pouch: 조회 · 정산의 JSON 모양, 빈 주머니의 code, 본인만 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class InkPouchApiTest {

    @MockitoBean StringRedisTemplate redisTemplate;

    @Autowired MockMvc mvc;
    @Autowired AuthTokenService tokens;
    @Autowired UserService userService;
    @Autowired PointWalletRepository wallets;

    private User user;
    private String toss;
    private String bearer;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenReturn(true);
        when(ops.increment(anyString())).thenReturn(1L);
        user = userService.createUser("toss_pouch_" + System.nanoTime(), "주머니");
        toss = user.getTossUserId();
        bearer = "Bearer " + tokens.issue(toss);
    }

    private void putInPouch(int amount) {
        PointWallet w = wallets.findByUserId(user.getId()).orElseThrow();
        w.addToPouch(amount, 100);
        wallets.save(w);
    }

    private int balance() { return wallets.findByUserId(user.getId()).orElseThrow().getBalance(); }

    private ResultActions settle(boolean withAd, String requestId) throws Exception {
        return mvc.perform(post("/api/point/pouch/settle").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                .content("{\"tossUserId\":\"" + toss + "\",\"withAd\":" + withAd + ",\"requestId\":\"" + requestId + "\",\"watchMs\":20000}"));
    }

    @Test
    void 조회는_양_상한_가득_배수_광고_남은_횟수_다음_시각을_돌려준다() throws Exception {
        putInPouch(100);
        mvc.perform(get("/api/point/pouch/" + toss).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(100))
                .andExpect(jsonPath("$.cap").value(100))
                .andExpect(jsonPath("$.full").value(true))
                .andExpect(jsonPath("$.adMultiplier").value(3))
                .andExpect(jsonPath("$.adRemaining").value(10))
                .andExpect(jsonPath("$.adNextAt").value(0))
                .andExpect(jsonPath("$.adNextInSeconds").value(0));
    }

    @Test
    void 정산하면_잔액에_들어가고_주머니가_빈다() throws Exception {
        putInPouch(35);
        int before = balance();
        settle(false, "req-1")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.settled").value(35))
                .andExpect(jsonPath("$.balance").value(before + 35))
                .andExpect(jsonPath("$.pouch.amount").value(0))
                .andExpect(jsonPath("$.pouch.full").value(false))
                .andExpect(jsonPath("$.pouch.adRemaining").value(10));
        assertThat(balance()).isEqualTo(before + 35);

        settle(false, "req-1").andExpect(status().isOk()).andExpect(jsonPath("$.settled").value(35));   // 다시 보내도 한 번만
        assertThat(balance()).isEqualTo(before + 35);
    }

    @Test
    void 광고_정산은_세_배다() throws Exception {
        putInPouch(20);
        int before = balance();
        settle(true, "req-ad").andExpect(status().isOk()).andExpect(jsonPath("$.settled").value(60));
        assertThat(balance()).isEqualTo(before + 60);
    }

    @Test
    void 빈_주머니는_POUCH_EMPTY() throws Exception {
        settle(false, "req-empty")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("POUCH_EMPTY"));
    }

    @Test
    void 남의_주머니는_못_본다() throws Exception {
        User other = userService.createUser("toss_pouch_other_" + System.nanoTime(), "남");
        mvc.perform(get("/api/point/pouch/" + other.getTossUserId()).header("Authorization", bearer))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isIn(401, 403));
    }
}
