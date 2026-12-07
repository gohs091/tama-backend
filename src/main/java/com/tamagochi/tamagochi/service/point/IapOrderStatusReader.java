package com.tamagochi.tamagochi.service.point;

/**
 * 인앱결제 주문이 토스에서 지금 어떤 상태인지 읽는다 (환불 처리 화면이 "환불이 끝났는지"를 볼 때 쓴다).
 * 지급 때의 결제 확인({@link IapOrderVerifier})과 같은 설정(tamagotchi.iap.verify)으로 구현을 고른다.
 */
public interface IapOrderStatusReader {

    /** 토스가 환불을 끝낸 주문의 상태 값 */
    String REFUNDED = "REFUNDED";

    /** 확인이 꺼져 있을 때(skip) 돌려주는 상태 값. 토스의 상태가 아니다 */
    String CHECK_OFF = "CHECK_OFF";

    /** 토스에 실제로 묻는 구현이면 true. false 면 상태를 알 수 없다(로컬 개발 · 테스트) */
    boolean enabled();

    /** 주문 상태를 읽는다. 토스 호출이 실패하면 IllegalStateException */
    IapOrderStatus read(String orderId);

    /**
     * status: PURCHASED · PAYMENT_COMPLETED · FAILED · REFUNDED · ORDER_IN_PROGRESS · NOT_FOUND · MINIAPP_MISMATCH · ERROR (확인이 꺼져 있으면 CHECK_OFF).
     * statusDeterminedAt: 그 상태가 된 시각(한국 시간, 환불이면 환불된 시각). sku · statusDeterminedAt · reason 은 없을 수 있다.
     * checked: 토스에 실제로 물어본 결과인지.
     */
    record IapOrderStatus(String orderId, String status, String sku, String statusDeterminedAt, String reason, boolean checked) {

        /** 토스에 물어봤고 환불이 끝난 주문인가 */
        public boolean refunded() {
            return checked && REFUNDED.equals(status);
        }
    }
}
