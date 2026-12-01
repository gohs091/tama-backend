package com.tamagochi.tamagochi.service.sticker;

import com.tamagochi.tamagochi.domain.sticker.StickerEvent;
import com.tamagochi.tamagochi.domain.sticker.StickerEventType;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.service.auth.AuthTokenService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 스티커 API (켠 앱): 주소 · 응답 모양 · 오류 코드 · 화면 사건 · 인증. 프론트 메모(sticker-pack-api-note.md)와 같은 모양 */
class StickerApiTest extends StickerTestSupport {

    @Autowired MockMvc mvc;
    @Autowired AuthTokenService tokens;

    private String bearer(User u) {
        return "Bearer " + tokens.issue(u.getTossUserId());
    }

    private ResultActions postJson(User u, String path, String body) throws Exception {
        return mvc.perform(post(path).header("Authorization", bearer(u)).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    @DisplayName("수첩 · 문구점 · 뜯기 · 바꾸기의 응답 모양")
    void shapes() throws Exception {
        User u = newUser(600, 1);
        String id = u.getTossUserId();
        mvc.perform(get("/api/stickers/" + id).header("Authorization", bearer(u)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(34))
                .andExpect(jsonPath("$.owned").value(5))
                .andExpect(jsonPath("$.starter.given").value(true))
                .andExpect(jsonPath("$.coupons[0].pack").value("forest"))
                .andExpect(jsonPath("$.coupons[0].count").value(3))
                .andExpect(jsonPath("$.tiers.length()").value(4))
                .andExpect(jsonPath("$.dustRules.cost.BASIC").value(5))
                .andExpect(jsonPath("$.stickers.length()").value(34))
                .andExpect(jsonPath("$.stickers[0].id").value("border"))
                .andExpect(jsonPath("$.stickers[0].owned").value(true))
                .andExpect(jsonPath("$.stickers[0].starter").value(true));

        mvc.perform(get("/api/stickers/packs/" + id).header("Authorization", bearer(u)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(5))
                .andExpect(jsonPath("$.changedAt").value("2026-12-01"))
                .andExpect(jsonPath("$.wallet.ink").value(600))
                .andExpect(jsonPath("$.wallet.redInk").value(1))
                .andExpect(jsonPath("$.wallet.coupons").value(3))
                .andExpect(jsonPath("$.packs[0].prices[1].pay").value("INK"))
                .andExpect(jsonPath("$.packs[0].prices[1].options[0].amount").value(500))
                .andExpect(jsonPath("$.packs[0].prices[1].options[0].canBuy").value(true))
                .andExpect(jsonPath("$.packs[0].odds.tiers[0].stickers[0].percent").value("1.15%"))
                .andExpect(jsonPath("$.packs[0].odds.pity.after").value(10))
                .andExpect(jsonPath("$.packs[0].rules.length()").value(5));

        postJson(u, "/api/stickers/packs/open", "{\"tossUserId\":\"" + id + "\",\"pack\":\"forest\",\"pay\":\"COUPON\",\"count\":1,\"requestId\":\"r-1\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requestId").value("r-1"))
                .andExpect(jsonPath("$.replay").value(false))
                .andExpect(jsonPath("$.pay").value("COUPON"))
                .andExpect(jsonPath("$.packs[0].seq").value(1))
                .andExpect(jsonPath("$.packs[0].cards.length()").value(2))
                .andExpect(jsonPath("$.packs[0].cards[0].isNew").value(true))
                .andExpect(jsonPath("$.wallet.coupons").value(2))
                .andExpect(jsonPath("$.pityAfter").value(10));

        postJson(u, "/api/stickers/packs/open", "{\"tossUserId\":\"" + id + "\",\"pack\":\"forest\",\"pay\":\"INK\",\"count\":5,\"requestId\":\"r-2\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NOT_ENOUGH_INK"));

        postJson(u, "/api/stickers/exchange", "{\"tossUserId\":\"" + id + "\",\"sticker\":\"border\",\"requestId\":\"x-1\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NOT_EXCHANGEABLE"));
    }

    @Test
    @DisplayName("화면 사건: 늘 204. 맞는 것만 sticker_event 에 남고(따로 도는 스레드), 모르는 것 · 서버가 적는 사건은 버린다")
    void appEvents() throws Exception {
        User u = newUser(0, 0);
        String id = u.getTossUserId();
        for (String body : List.of(
                "{\"type\":\"SHOP_OPEN\",\"pack\":\"forest\"}",
                "{\"type\":\"ODDS_VIEW\",\"pack\":\"forest\",\"detail\":\"CARDS\"}",
                "{\"type\":\"BUY_CANCEL\",\"pack\":\"forest\",\"detail\":\"RED_INK\",\"count\":5}",
                "{\"type\":\"OPEN_SHOW\",\"detail\":\"SKIP\",\"count\":1}",
                "{\"type\":\"ALBUM_OPEN\"}",
                "{\"type\":\"STARTER\"}",
                "{\"type\":\"NOPE\"}",
                "{\"type\":\"ODDS_VIEW\",\"detail\":\"<script>\"}")) {
            postJson(u, "/api/stickers/events", body.replace("{", "{\"tossUserId\":\"" + id + "\",")).andExpect(status().isNoContent());
        }
        List<StickerEvent> got = List.of();
        for (int i = 0; i < 50 && got.size() < 5; i++) {
            Thread.sleep(50);
            got = eventRepository.findByUserIdOrderByIdAsc(u.getId());
        }
        assertThat(got).extracting(StickerEvent::getType).containsExactlyInAnyOrder(StickerEventType.SHOP_OPEN, StickerEventType.ODDS_VIEW,
                StickerEventType.BUY_CANCEL, StickerEventType.OPEN_SHOW, StickerEventType.ALBUM_OPEN);
        StickerEvent cancel = got.stream().filter(e -> e.getType() == StickerEventType.BUY_CANCEL).findFirst().orElseThrow();
        assertThat(cancel.getDetail()).isEqualTo("RED_INK");
        assertThat(cancel.getAmount()).isEqualTo(5);
        assertThat(cancel.getPackId()).isEqualTo("forest");
    }

    @Test
    @DisplayName("토큰이 없으면 401, 남의 tossUserId 면 403")
    void auth() throws Exception {
        User u = newUser(0, 0), other = newUser(0, 0);
        mvc.perform(get("/api/stickers/" + u.getTossUserId())).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/stickers/packs/" + other.getTossUserId()).header("Authorization", bearer(u))).andExpect(status().isForbidden());
    }
}
