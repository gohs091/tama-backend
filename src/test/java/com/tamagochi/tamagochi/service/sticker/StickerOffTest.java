package com.tamagochi.tamagochi.service.sticker;

import com.tamagochi.tamagochi.TowerLunchTestSupport;
import com.tamagochi.tamagochi.controller.sticker.StickerController;
import com.tamagochi.tamagochi.domain.spar.SparRoster;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.sticker.*;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
import com.tamagochi.tamagochi.service.plaza.HuntService;
import com.tamagochi.tamagochi.service.plaza.PlazaService.HuntResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 스위치가 꺼진 앱(지금 운영과 같은 기본 설정): 스티커 API · 서비스 빈이 없고, 주소는 404, 광장 사냥은 스티커 쪽에 아무것도 쓰지 않는다.
 * 기본 설정의 앱을 쓰므로(TowerLunchTestSupport 와 같은 앱) tamagotchi.sticker.* 를 따로 넣지 않는다.
 */
class StickerOffTest extends TowerLunchTestSupport {

    @Autowired ApplicationContext context;
    @Autowired MockMvc mvc;
    @Autowired AuthTokenService tokens;
    @Autowired HuntService huntService;
    @Autowired StickerHuntHook hook;
    @Autowired StickerAccountRepository accounts;
    @Autowired StickerStockRepository stocks;
    @Autowired StickerPackStockRepository packStocks;
    @Autowired StickerPackOpenRepository opens;
    @Autowired StickerPackGrantRepository grants;
    @Autowired StickerPackCardRepository cards;
    @Autowired StickerEventRepository events;

    private long stickerRows() {
        return accounts.count() + stocks.count() + packStocks.count() + opens.count() + grants.count() + cards.count() + events.count();
    }

    @Test
    @DisplayName("꺼져 있으면 스티커 빈이 없다 (표도 읽지 않는다). 광장 자리(StickerHuntHook)만 있고 null 을 돌려준다")
    void noBeans() {
        assertThat(context.getBeanNamesForType(StickerService.class)).isEmpty();
        assertThat(context.getBeanNamesForType(StickerPackDropService.class)).isEmpty();
        assertThat(context.getBeanNamesForType(StickerEventRecorder.class)).isEmpty();
        assertThat(context.getBeanNamesForType(StickerController.class)).isEmpty();
        assertThat(context.getBeanNamesForType(com.tamagochi.tamagochi.domain.sticker.StickerCatalog.class)).isEmpty();
        assertThat(hook.pick(1L, "snail")).isNull();
    }

    @Test
    @DisplayName("꺼져 있으면 /api/stickers/** 는 404 (토큰이 있어도)")
    void notFound() throws Exception {
        User u = newUser(0, 50);
        String bearer = "Bearer " + tokens.issue(u.getTossUserId());
        mvc.perform(get("/api/stickers/" + u.getTossUserId()).header("Authorization", bearer)).andExpect(status().isNotFound());
        mvc.perform(get("/api/stickers/packs/" + u.getTossUserId()).header("Authorization", bearer)).andExpect(status().isNotFound());
        mvc.perform(post("/api/stickers/packs/open").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                .content("{\"tossUserId\":\"" + u.getTossUserId() + "\",\"pack\":\"forest\",\"pay\":\"INK\",\"requestId\":\"a\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/stickers/events").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                .content("{\"tossUserId\":\"" + u.getTossUserId() + "\",\"type\":\"SHOP_OPEN\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("꺼져 있으면 광장 사냥은 예전과 같다: 덤 없음(sticker=null), 스티커 테이블에 한 줄도 쓰지 않는다")
    @SuppressWarnings("unchecked")
    void huntUnchanged() {
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenReturn(true);
        User u = newUser(0, 60);
        long before = stickerRows();
        String enemy = SparRoster.all().get(0).id();
        for (int i = 0; i < 12; i++) {
            HuntResult r = huntService.hunt(u.getId(), enemy, i % 10 == 9);
            assertThat(r.ok()).isTrue();
            assertThat(r.sticker()).isNull();
        }
        assertThat(stickerRows()).isEqualTo(before);
    }
}
