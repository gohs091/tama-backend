package com.tamagochi.tamagochi.service.farm;

import com.tamagochi.tamagochi.controller.farm.FarmController;
import com.tamagochi.tamagochi.controller.yard.YardController;
import com.tamagochi.tamagochi.domain.farm.FarmCatalog;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.domain.yard.YardCatalog;
import com.tamagochi.tamagochi.repository.point.PointWalletRepository;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.economy.EconomyTestClock;
import com.tamagochi.tamagochi.service.farm.FarmService.Closed;
import com.tamagochi.tamagochi.service.user.UserService;
import com.tamagochi.tamagochi.service.yard.YardService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@Import(EconomyTestClock.Config.class)
class FarmCloseTest {

    @MockitoBean StringRedisTemplate redisTemplate;

    @Autowired FarmService farmService;
    @Autowired YardService yardService;
    @Autowired UserService userService;
    @Autowired PointWalletRepository wallets;
    @Autowired FarmController farmController;
    @Autowired YardController yardController;
    @Autowired EconomyTestClock clock;

    private User user;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenReturn(true);
        clock.now = Instant.parse("2026-12-02T03:00:00Z");
        user = userService.createUser("toss_farm_close_" + System.nanoTime(), "농부");
        setInk(1000);
    }

    private int ink() {
        return wallets.findByUserId(user.getId()).orElseThrow().getBalance();
    }

    private void setInk(int amount) {
        var wallet = wallets.findByUserId(user.getId()).orElseThrow();
        wallet.use(wallet.getBalance());
        wallet.charge(amount);
        wallets.save(wallet);
    }

    @Test
    @DisplayName("잉크로 사기: 열매 값 × 10 만큼 잉크만 줄고 열매는 그대로다. 같은 것을 또 사도 살 때마다 차감한다")
    void buysWithInk() {
        yardService.devAddFruit(user, 50);
        YardService.View bought = yardService.buyProp(user, "bush", null, null, null, true);
        assertThat(bought.props()).containsEntry("bush", 1);
        assertThat(bought.fruit()).isEqualTo(50);
        assertThat(bought.balance()).isEqualTo(970);
        assertThat(yardService.buyProp(user, "bush", null, null, null, true).props()).containsEntry("bush", 2);
        assertThat(ink()).isEqualTo(940);

        YardService.View bed = yardService.buyProp(user, "bed-wood", "r-bed", 500, 800, true);
        assertThat(bed.slots()).containsEntry("r-bed", "bed-wood");
        assertThat(bed.fruit()).isEqualTo(50);
        assertThat(ink()).isEqualTo(820);
        assertThat(bed.inkPerFruit()).isEqualTo(YardCatalog.INK_PER_FRUIT);
    }

    @Test
    @DisplayName("잉크로 사기: 잉크가 모자라면 거절하고 아무것도 바뀌지 않는다")
    void refusesWithoutInk() {
        yardService.devAddFruit(user, 50);
        setInk(29);
        assertThatThrownBy(() -> yardService.buyProp(user, "bush", "s0", null, null, true)).hasMessageContaining("잉크가 모자라요");
        YardService.View after = yardService.get(user);
        assertThat(after.props()).isEmpty();
        assertThat(after.slots()).isEmpty();
        assertThat(after.fruit()).isEqualTo(50);
        assertThat(ink()).isEqualTo(29);
    }

    @Test
    @DisplayName("ink 없이 사면 예전처럼 열매로 산다")
    void buysWithFruit() {
        assertThatThrownBy(() -> yardService.buyProp(user, "bush", null, null, null, false)).hasMessageContaining("열매가 모자라요");
        yardService.devAddFruit(user, 5);
        assertThat(yardService.buyProp(user, "bush", null, null, null, false).fruit()).isEqualTo(2);
        assertThat(ink()).isEqualTo(1000);
    }

    @Test
    @DisplayName("농장 정리: 다 자란 밭은 열매로, 덜 자란 밭은 씨앗 값으로, 가진 열매까지 잉크로 바꾸고 밭을 비운다. 다시 불러도 더 주지 않고, 그 뒤에 생긴 것은 다시 바꿀 수 있다")
    void closes() {
        farmService.plant(user, 0, "strawberry");
        farmService.plant(user, 1, "blueberry");
        farmService.plant(user, 3, "pumpkin");
        yardService.devAddFruit(user, 7);
        clock.plusSeconds(4 * 3600);
        int before = ink();

        int fruit = 7 + FarmCatalog.crop("strawberry").fruit() + FarmCatalog.crop("blueberry").fruit();
        int seed = FarmCatalog.crop("pumpkin").seedCost();
        assertThat(farmService.close(user)).isEqualTo(new Closed(fruit, fruit * 10, seed));
        assertThat(ink()).isEqualTo(before + fruit * 10 + seed);
        FarmService.View farm = farmService.get(user);
        assertThat(farm.fruit()).isZero();
        assertThat(farm.plots()).allMatch(p -> p.crop() == null);
        assertThat(farm.plots()).filteredOn(FarmService.PlotView::open).hasSize(FarmCatalog.INITIAL_OPEN.size());

        assertThat(farmService.close(user)).isEqualTo(new Closed(0, 0, 0));
        assertThat(ink()).isEqualTo(before + fruit * 10 + seed);

        yardService.devAddFruit(user, 2);
        assertThat(farmService.close(user)).isEqualTo(new Closed(2, 20, 0));
        farmService.plant(user, 0, "strawberry");
        assertThat(farmService.close(user)).isEqualTo(new Closed(0, 0, FarmCatalog.crop("strawberry").seedCost()));
        assertThat(ink()).isEqualTo(before + fruit * 10 + seed + 20);
    }

    @Test
    @DisplayName("농장을 연 적 없는 사람이 정리해도 모두 0 이다")
    void closesNothing() {
        assertThat(farmService.close(user)).isEqualTo(new Closed(0, 0, 0));
        assertThat(ink()).isEqualTo(1000);
    }

    @Test
    @DisplayName("API: 마당 응답에 inkPerFruit 이 실리고, 사기는 ink 를 받고, 농장 정리는 fruit · ink · refunded 를 돌려준다")
    void api() throws Exception {
        String id = user.getTossUserId();
        MockMvc mvc = MockMvcBuilders.standaloneSetup(farmController, yardController)
                .defaultRequest(get("/").requestAttr(UserIdentity.AUTH_USER_ATTRIBUTE, id)).build();
        String me = "{\"tossUserId\":\"" + id + "\"";
        yardService.devAddFruit(user, 4);
        mvc.perform(get("/api/yard/" + id)).andExpect(status().isOk()).andExpect(jsonPath("$.inkPerFruit").value(10));
        mvc.perform(post("/api/yard/prop/buy").contentType(MediaType.APPLICATION_JSON).content(me + ",\"propId\":\"bush\",\"ink\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fruit").value(4))
                .andExpect(jsonPath("$.balance").value(970));
        mvc.perform(post("/api/yard/prop/buy").contentType(MediaType.APPLICATION_JSON).content(me + ",\"propId\":\"bush\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fruit").value(1))
                .andExpect(jsonPath("$.balance").value(970));
        mvc.perform(post("/api/farm/close").contentType(MediaType.APPLICATION_JSON).content(me + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fruit").value(1))
                .andExpect(jsonPath("$.ink").value(10))
                .andExpect(jsonPath("$.refunded").value(0));
    }
}
