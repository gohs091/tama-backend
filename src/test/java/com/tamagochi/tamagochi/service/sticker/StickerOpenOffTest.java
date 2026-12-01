package com.tamagochi.tamagochi.service.sticker;

import com.tamagochi.tamagochi.domain.sticker.StickerHuntDrop;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
import com.tamagochi.tamagochi.service.sticker.StickerViews.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 스티커는 켜고 봉지 뜯기만 끈 앱 (tamagotchi.sticker.open-enabled=false, 운영 기본 2026-12-01).
 * 뜯기는 잉크 · 붉은 잉크 · 쿠폰 모두 400 PACK_OPEN_OFF 이고 지갑 · 쿠폰 · 수첩 · 기록이 그대로다.
 * 수첩 · 첫 선물 · 문구점 읽기 · 별가루로 바꾸기 · 광장 덤은 그대로 된다.
 */
@TestPropertySource(properties = "tamagotchi.sticker.open-enabled=false")
class StickerOpenOffTest extends StickerTestSupport {

    @Autowired StickerPackDropService dropService;
    @Autowired MockMvc mvc;
    @Autowired AuthTokenService tokens;

    private long rows(User u) {
        return openRepository.findByUserIdOrderByIdAsc(u.getId()).size() + cardRepository.findByUserIdOrderByIdAsc(u.getId()).size()
                + grantRepository.findByUserIdOrderByIdAsc(u.getId()).size() + eventRepository.findByUserIdOrderByIdAsc(u.getId()).size()
                + stockRepository.findByUserId(u.getId()).size() + packStockRepository.findByUserId(u.getId()).size()
                + (accountRepository.findByUserId(u.getId()).isPresent() ? 1 : 0);
    }

    @Test
    @DisplayName("꺼져 있으면 잉크 · 붉은 잉크 · 쿠폰 뜯기가 모두 PACK_OPEN_OFF. 잉크 · 붉은 잉크 · 쿠폰 · 수첩 · 기록 · 결제 내역이 그대로다")
    void openIsRefused() {
        assertThat(stickerService.openEnabled()).isFalse();
        User u = newUser(5000, 10);
        Album before = stickerService.album(u);   // 첫 선물: 스티커 다섯 · 쿠폰 셋
        assertThat(coupons(u)).isEqualTo(3);
        long rowsBefore = rows(u);
        long txBefore = transactionRepository.count();

        for (String pay : List.of("INK", "RED_INK", "COUPON")) {
            for (int n : List.of(1, 5)) {
                assertCode(() -> stickerService.open(u, "forest", rid(), pay, n), "PACK_OPEN_OFF");
            }
        }
        // 잘못된 요청 · 같은 requestId 도 먼저 꺼짐으로 거절한다 (아무것도 보지 않는다)
        assertCode(() -> stickerService.open(u, "nope", rid(), "INK", 1), "PACK_OPEN_OFF");
        assertCode(() -> stickerService.open(u, "forest", "same", "COUPON", 1), "PACK_OPEN_OFF");
        assertCode(() -> stickerService.open(u, "forest", "same", "COUPON", 1), "PACK_OPEN_OFF");

        assertThat(ink(u)).isEqualTo(5000);
        assertThat(red(u)).isEqualTo(10);
        assertThat(coupons(u)).isEqualTo(3);
        assertThat(sinceTop(u)).isZero();
        assertThat(rows(u)).isEqualTo(rowsBefore);
        assertThat(openRepository.findByUserIdOrderByIdAsc(u.getId())).isEmpty();
        assertThat(transactionRepository.count()).isEqualTo(txBefore);
        Album after = stickerService.album(u);
        assertThat(after.owned()).isEqualTo(before.owned());
        assertThat(after.dust()).isEqualTo(before.dust());
        assertThat(redisKeys).noneMatch(k -> k.contains("sticker-open"));
    }

    @Test
    @DisplayName("꺼져 있으면 API 는 400 + code PACK_OPEN_OFF (다른 거절과 같은 꼴). 문구점은 그대로 읽히고 값마다 block = PACK_OPEN_OFF")
    void api() throws Exception {
        User u = newUser(600, 1);
        String id = u.getTossUserId();
        String bearer = "Bearer " + tokens.issue(id);
        mvc.perform(get("/api/stickers/" + id).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.starter.given").value(true))
                .andExpect(jsonPath("$.owned").value(5))
                .andExpect(jsonPath("$.coupons[0].count").value(3));
        mvc.perform(get("/api/stickers/packs/" + id).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.wallet.ink").value(600))
                .andExpect(jsonPath("$.packs[0].prices[1].pay").value("INK"))
                .andExpect(jsonPath("$.packs[0].prices[1].options[0].amount").value(500))
                .andExpect(jsonPath("$.packs[0].prices[1].options[0].canBuy").value(false))
                .andExpect(jsonPath("$.packs[0].prices[1].options[0].block").value("PACK_OPEN_OFF"))
                .andExpect(jsonPath("$.packs[0].prices[0].options[0].block").value("PACK_OPEN_OFF"))
                .andExpect(jsonPath("$.packs[0].odds.pity.after").value(10));
        for (String pay : List.of("INK", "RED_INK", "COUPON")) {
            mvc.perform(post("/api/stickers/packs/open").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"tossUserId\":\"" + id + "\",\"pack\":\"forest\",\"pay\":\"" + pay + "\",\"count\":1,\"requestId\":\"o-" + pay + "\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("PACK_OPEN_OFF"));
        }
        assertThat(ink(u)).isEqualTo(600);
        assertThat(red(u)).isEqualTo(1);
        assertThat(coupons(u)).isEqualTo(3);
        mvc.perform(post("/api/stickers/events").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tossUserId\":\"" + id + "\",\"type\":\"SHOP_OPEN\"}"))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("꺼져 있어도 광장 덤(쿠폰 · 스티커)은 들어간다")
    void huntStillDrops() {
        User u = newUser(0, 0);
        assertThat(dropService.on()).isTrue();
        StickerHuntDrop c = dropService.roll(u.getId(), "snail", 0.0, 0.9, 0.5);
        assertThat(c.coupon()).isEqualTo(new StickerHuntDrop.Coupon("forest", 1));
        StickerHuntDrop s = dropService.roll(u.getId(), "boar", 0.9, 0.0, 0.5);
        assertThat(s.sticker()).isNotNull();
        assertThat(coupons(u)).isEqualTo(1);
        assertThat(stockRepository.findByUserId(u.getId())).hasSize(1);
    }

    @Test
    @DisplayName("꺼져 있어도 별가루로 바꾸기는 된다 (별가루만 쓰고 잉크 · 붉은 잉크는 건드리지 않는다)")
    void exchangeStillWorks() {
        User u = newUser(100, 1);
        stickerService.album(u);
        giveDust(u, 100);
        ExchangeResult r = stickerService.exchange(u, "mirror", rid());
        assertThat(r.dustSpent()).isEqualTo(60);
        assertThat(dust(u)).isEqualTo(40);
        assertThat(ink(u)).isEqualTo(100);
        assertThat(red(u)).isEqualTo(1);
    }
}
