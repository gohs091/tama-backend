package com.tamagochi.tamagochi;

import com.tamagochi.tamagochi.domain.invasion.InvasionRules;
import com.tamagochi.tamagochi.domain.point.PointTransaction;
import com.tamagochi.tamagochi.domain.point.PointWallet;
import com.tamagochi.tamagochi.domain.point.TransactionStatus;
import com.tamagochi.tamagochi.domain.point.TransactionType;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.point.PointTransactionRepository;
import com.tamagochi.tamagochi.repository.point.PointWalletRepository;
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
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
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
        @Autowired PointWalletRepository wallets;
        @Autowired PointTransactionRepository transactions;

        @Test
        @DisplayName("환불 처리: 관리자 키로 보호되고, 주문을 찾아 잉크를 거두며, 다시 불러도 한 번만 빠진다 (진짜 DB · 토스 확인은 꺼진 설정)")
        void refundFlow() throws Exception {
            mvc.perform(get("/api/admin/refunds/recent")).andExpect(status().isForbidden());
            mvc.perform(get("/api/admin/refunds/recent").header("X-Admin-Key", "wrong")).andExpect(status().isForbidden());

            // 붉은 잉크 10개를 사고 그 뒤로 4개를 쓴 유저 (지갑에 6개)
            String tag = Long.toString(System.nanoTime(), 36);
            String orderId = "wiring-order-" + tag;
            String nickname = "환불" + tag;
            User u = userService.createUser("toss_refund_" + tag, nickname);
            transactions.save(PointTransaction.builder().user(u).idempotencyKey("iap-" + orderId).type(TransactionType.EARN)
                    .amount(10).status(TransactionStatus.SUCCESS).currency(PointTransaction.RED_INK).build());
            transactions.save(PointTransaction.builder().user(u).idempotencyKey("reduse-wiring-" + tag).type(TransactionType.USE)
                    .amount(4).status(TransactionStatus.SUCCESS).currency(PointTransaction.RED_INK).build());
            PointWallet wallet = wallets.findByUserId(u.getId()).orElseThrow();
            wallet.chargeRedInk(6);
            wallets.save(wallet);

            mvc.perform(get("/api/admin/refunds/orders").param("orderId", orderId).header("X-Admin-Key", "wiring-test-key"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.orders.length()").value(1))
                    .andExpect(jsonPath("$.orders[0].kind").value("INK"))
                    .andExpect(jsonPath("$.orders[0].user.nickname").value(nickname))
                    .andExpect(jsonPath("$.orders[0].granted").value(10))
                    .andExpect(jsonPath("$.orders[0].product.priceWon").value(1100))
                    .andExpect(jsonPath("$.orders[0].wallet.redInk").value(6))
                    .andExpect(jsonPath("$.orders[0].redInkSpentAfter").value(4))
                    .andExpect(jsonPath("$.orders[0].redInkBoughtAfter").value(0))
                    .andExpect(jsonPath("$.orders[0].hint").value("PARTIAL"))
                    .andExpect(jsonPath("$.orders[0].refundableAmount").value(6))
                    .andExpect(jsonPath("$.orders[0].reclaim.done").value(false));
            mvc.perform(get("/api/admin/refunds/orders").param("nickname", nickname).header("X-Admin-Key", "wiring-test-key"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.users[0].id").value(u.getId()))
                    .andExpect(jsonPath("$.orders[0].orderId").value(orderId));

            // 테스트 설정은 토스 확인이 꺼져 있다: 상태는 "확인 꺼짐", 거두기는 묻지 않고 진행한다
            mvc.perform(get("/api/admin/refunds/orders/" + orderId + "/toss-status").header("X-Admin-Key", "wiring-test-key"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("CHECK_OFF"))
                    .andExpect(jsonPath("$.checked").value(false));
            mvc.perform(post("/api/admin/refunds/scan").header("X-Admin-Key", "wiring-test-key"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.checkOff").value(true));

            mvc.perform(post("/api/admin/refunds/orders/" + orderId + "/reclaim").header("X-Admin-Key", "wiring-test-key")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"wiring\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.reclaimed").value(6))
                    .andExpect(jsonPath("$.shortfall").value(4))
                    .andExpect(jsonPath("$.alreadyReclaimed").value(false))
                    .andExpect(jsonPath("$.wallet.redInk").value(0));
            mvc.perform(post("/api/admin/refunds/orders/" + orderId + "/reclaim").header("X-Admin-Key", "wiring-test-key"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.reclaimed").value(6))
                    .andExpect(jsonPath("$.alreadyReclaimed").value(true));
            assertThat(wallets.findByUserId(u.getId()).orElseThrow().redInkBalance()).isZero();
            PointTransaction reclaim = transactions.findByIdempotencyKey("refund-" + orderId).orElseThrow();
            assertThat(reclaim.getType()).isEqualTo(TransactionType.USE);
            assertThat(reclaim.getAmount()).isEqualTo(6);
            assertThat(reclaim.getCurrency()).isEqualTo(PointTransaction.RED_INK);

            // 거둔 기록은 "그 뒤로 쓴 붉은 잉크"에 넣지 않는다
            mvc.perform(get("/api/admin/refunds/orders").param("orderId", orderId).header("X-Admin-Key", "wiring-test-key"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.orders[0].redInkSpentAfter").value(4))
                    .andExpect(jsonPath("$.orders[0].hint").value("USED"))
                    .andExpect(jsonPath("$.orders[0].reclaim.done").value(true))
                    .andExpect(jsonPath("$.orders[0].reclaim.amount").value(6));
            mvc.perform(get("/api/admin/refunds/recent").header("X-Admin-Key", "wiring-test-key"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.orders[?(@.orderId=='" + orderId + "')].reclaimed").value(true))
                    .andExpect(jsonPath("$.orders[?(@.orderId=='" + orderId + "')].reclaimedAmount").value(6));
        }

        @Test
        @DisplayName("환불 처리 화면(/admin/refunds.html)은 로그인 없이 열리고 검색에 잡히지 않게 표시돼 있다")
        void refundPageIsServed() throws Exception {
            mvc.perform(get("/admin/refunds.html"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("<meta name=\"robots\" content=\"noindex\">")))
                    .andExpect(content().string(containsString("X-Admin-Key")));
        }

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
            mvc.perform(get("/api/admin/refunds/recent").header("X-Admin-Key", "anything")).andExpect(status().isNotFound());
            mvc.perform(post("/api/admin/refunds/orders/o1/reclaim").header("X-Admin-Key", "anything")).andExpect(status().isNotFound());
        }
    }
}
