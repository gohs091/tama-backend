package com.tamagochi.tamagochi.service.point;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamagochi.tamagochi.service.point.IapOrderStatusReader.IapOrderStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class IapOrderStatusReaderTest {

    private static IapOrderStatus parse(String json) throws Exception {
        return TossIapOrderStatusReader.parse("o1", new ObjectMapper().readTree(json));
    }

    @Test
    @DisplayName("환불된 주문: 상태 · 상품 · 환불된 시각 · 사유를 그대로 읽는다")
    void refunded() throws Exception {
        IapOrderStatus s = parse("{\"resultType\":\"SUCCESS\",\"success\":{\"orderId\":\"o1\",\"sku\":\"sku-1\","
                + "\"status\":\"REFUNDED\",\"statusDeterminedAt\":\"2026-12-05T13:20:00\",\"reason\":\"고객 요청\"}}");

        assertThat(s).isEqualTo(new IapOrderStatus("o1", "REFUNDED", "sku-1", "2026-12-05T13:20:00", "고객 요청", true));
        assertThat(s.refunded()).isTrue();
    }

    @Test
    @DisplayName("구매 완료 주문은 환불된 주문이 아니다")
    void purchased() throws Exception {
        IapOrderStatus s = parse("{\"resultType\":\"SUCCESS\",\"success\":{\"orderId\":\"o1\",\"sku\":\"sku-1\",\"status\":\"PURCHASED\"}}");

        assertThat(s.status()).isEqualTo("PURCHASED");
        assertThat(s.refunded()).isFalse();
        assertThat(s.reason()).isNull();
    }

    @Test
    @DisplayName("없는 주문은 상품 · 시각 없이 상태만 온다")
    void notFound() throws Exception {
        IapOrderStatus s = parse("{\"resultType\":\"SUCCESS\",\"success\":{\"orderId\":\"o1\",\"status\":\"NOT_FOUND\"}}");

        assertThat(s).isEqualTo(new IapOrderStatus("o1", "NOT_FOUND", null, null, null, true));
    }

    @Test
    @DisplayName("토스가 실패로 답하면 ERROR 로 두고 사유를 싣는다")
    void fail() throws Exception {
        IapOrderStatus s = parse("{\"resultType\":\"FAIL\",\"error\":{\"errorCode\":\"E1\",\"reason\":\"잘못된 요청\"}}");

        assertThat(s.status()).isEqualTo("ERROR");
        assertThat(s.reason()).isEqualTo("잘못된 요청");
        assertThat(s.refunded()).isFalse();
    }

    @Test
    @DisplayName("확인이 꺼진 구현은 토스에 묻지 않고 '확인 꺼짐'이라고 답한다")
    void skip() {
        SkipIapOrderStatusReader reader = new SkipIapOrderStatusReader();
        IapOrderStatus s = reader.read("o1");

        assertThat(reader.enabled()).isFalse();
        assertThat(s.status()).isEqualTo(IapOrderStatusReader.CHECK_OFF);
        assertThat(s.checked()).isFalse();
        assertThat(s.refunded()).isFalse();
        assertThat(s.reason()).startsWith("확인 꺼짐");
    }
}
