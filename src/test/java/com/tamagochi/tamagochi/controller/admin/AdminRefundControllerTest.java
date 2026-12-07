package com.tamagochi.tamagochi.controller.admin;

import com.tamagochi.tamagochi.domain.refund.RefundHints;
import com.tamagochi.tamagochi.exception.GlobalExceptionHandler;
import com.tamagochi.tamagochi.service.point.IapOrderStatusReader.IapOrderStatus;
import com.tamagochi.tamagochi.service.refund.RefundAdminService;
import com.tamagochi.tamagochi.service.refund.RefundAdminService.InkOrder;
import com.tamagochi.tamagochi.service.refund.RefundAdminService.Lookup;
import com.tamagochi.tamagochi.service.refund.RefundAdminService.ProductView;
import com.tamagochi.tamagochi.service.refund.RefundAdminService.ReclaimResult;
import com.tamagochi.tamagochi.service.refund.RefundAdminService.ReclaimView;
import com.tamagochi.tamagochi.service.refund.RefundAdminService.UserView;
import com.tamagochi.tamagochi.service.refund.RefundAdminService.WalletView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminRefundControllerTest {

    private static final String KEY = "secret-admin-key";

    private RefundAdminService refunds;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        refunds = mock(RefundAdminService.class);
        AdminRefundController controller = new AdminRefundController(refunds);
        ReflectionTestUtils.setField(controller, "adminKey", KEY);
        mvc = MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String key) throws Exception {
        return mvc.perform(key == null ? request : request.header("X-Admin-Key", key));
    }

    private static InkOrder inkOrder() {
        return new InkOrder("INK", "o1", new UserView(1L, "K7Q2-9XMA", "용감한 연필"), "2026-12-05T09:30:15", "RED", false, 10,
                new ProductView("붉은 잉크 10개", "sku-10", 1100), new WalletView(10, 300), 0, 0, null,
                RefundHints.InkUse.UNUSED, 10, new ReclaimView(false, 0, null));
    }

    @Test
    @DisplayName("관리자 키가 없거나 틀리면 모든 엔드포인트가 403이고 아무 일도 하지 않는다")
    void wrongKey() throws Exception {
        for (String key : new String[]{null, "wrong", ""}) {
            call(get("/api/admin/refunds/orders").param("orderId", "o1"), key).andExpect(status().isForbidden());
            call(get("/api/admin/refunds/orders/o1/toss-status"), key).andExpect(status().isForbidden());
            call(post("/api/admin/refunds/orders/o1/reclaim").contentType(MediaType.APPLICATION_JSON).content("{}"), key)
                    .andExpect(status().isForbidden());
            call(get("/api/admin/refunds/recent"), key).andExpect(status().isForbidden());
            call(post("/api/admin/refunds/scan"), key).andExpect(status().isForbidden());
        }
        verifyNoInteractions(refunds);
    }

    @Test
    @DisplayName("주문 번호로 찾으면 주문과 판단을 돌려준다")
    void lookupByOrderId() throws Exception {
        when(refunds.lookup("o1", null, null)).thenReturn(new Lookup(List.of(), List.of(inkOrder())));

        call(get("/api/admin/refunds/orders").param("orderId", "o1"), KEY)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orders[0].kind").value("INK"))
                .andExpect(jsonPath("$.orders[0].orderId").value("o1"))
                .andExpect(jsonPath("$.orders[0].user.userCode").value("K7Q2-9XMA"))
                .andExpect(jsonPath("$.orders[0].product.priceWon").value(1100))
                .andExpect(jsonPath("$.orders[0].wallet.redInk").value(10))
                .andExpect(jsonPath("$.orders[0].hint").value("UNUSED"))
                .andExpect(jsonPath("$.orders[0].refundableAmount").value(10))
                .andExpect(jsonPath("$.orders[0].reclaim.done").value(false));
    }

    @Test
    @DisplayName("찾을 것을 안 넣으면 400")
    void lookupNeedsParam() throws Exception {
        when(refunds.lookup(null, null, null)).thenThrow(new IllegalArgumentException("주문 번호 · 유저 코드 · 닉네임 가운데 하나를 넣어 주세요."));

        call(get("/api/admin/refunds/orders"), KEY).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("토스 상태를 그대로 돌려준다")
    void tossStatus() throws Exception {
        when(refunds.tossStatus("o1")).thenReturn(new IapOrderStatus("o1", "REFUNDED", "sku-10", "2026-12-06T09:00:00", "고객 요청", true));

        call(get("/api/admin/refunds/orders/o1/toss-status"), KEY)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REFUNDED"))
                .andExpect(jsonPath("$.sku").value("sku-10"))
                .andExpect(jsonPath("$.statusDeterminedAt").value("2026-12-06T09:00:00"))
                .andExpect(jsonPath("$.reason").value("고객 요청"));
    }

    @Test
    @DisplayName("거두기: 본문의 양 · 메모 · force 를 넘기고 결과를 돌려준다")
    void reclaim() throws Exception {
        when(refunds.reclaim("o1", 4, "콘솔 승인", true))
                .thenReturn(new ReclaimResult("o1", "RED", 4, 4, 0, false, new WalletView(6, 300), "2026-12-07T12:00:00", "4개를 거뒀어요."));

        call(post("/api/admin/refunds/orders/o1/reclaim").contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":4,\"note\":\"콘솔 승인\",\"force\":true}"), KEY)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reclaimed").value(4))
                .andExpect(jsonPath("$.shortfall").value(0))
                .andExpect(jsonPath("$.alreadyReclaimed").value(false))
                .andExpect(jsonPath("$.wallet.redInk").value(6));
    }

    @Test
    @DisplayName("거두기: 본문이 없으면 준 만큼 · force 없이 부른다")
    void reclaimWithoutBody() throws Exception {
        when(refunds.reclaim("o1", null, null, false))
                .thenReturn(new ReclaimResult("o1", "RED", 10, 10, 0, false, new WalletView(0, 300), "2026-12-07T12:00:00", "10개를 거뒀어요."));

        call(post("/api/admin/refunds/orders/o1/reclaim"), KEY).andExpect(status().isOk()).andExpect(jsonPath("$.reclaimed").value(10));
    }

    @Test
    @DisplayName("거두기: 환불되지 않은 주문이라 거절되면 400 과 까닭을 돌려준다")
    void reclaimRefused() throws Exception {
        when(refunds.reclaim(anyString(), any(), any(), anyBoolean()))
                .thenThrow(new IllegalStateException("토스에서 아직 환불이 끝난 주문이 아니에요 (지금 상태: PURCHASED). 환불이 끝난 뒤에 거둬 주세요."));

        call(post("/api/admin/refunds/orders/o1/reclaim").contentType(MediaType.APPLICATION_JSON).content("{}"), KEY)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("PURCHASED")));
    }

    @Test
    @DisplayName("최근 주문은 기본 30일, 환불된 주문 찾기는 기본 14일")
    void defaults() throws Exception {
        when(refunds.recent(anyInt())).thenReturn(new RefundAdminService.Recent(30, List.of()));
        when(refunds.scan(anyInt())).thenReturn(new RefundAdminService.ScanResult(14, 0, 0, 0, false, false, "0건 가운데 0건을 확인했어요.", List.of()));

        call(get("/api/admin/refunds/recent"), KEY).andExpect(status().isOk()).andExpect(jsonPath("$.days").value(30));
        call(post("/api/admin/refunds/scan"), KEY).andExpect(status().isOk()).andExpect(jsonPath("$.checked").value(0));
        call(get("/api/admin/refunds/recent").param("days", "7"), KEY).andExpect(status().isOk());

        verify(refunds).recent(30);
        verify(refunds).recent(7);
        verify(refunds).scan(14);
    }
}
