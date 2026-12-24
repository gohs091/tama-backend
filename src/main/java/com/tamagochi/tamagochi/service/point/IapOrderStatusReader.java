package com.tamagochi.tamagochi.service.point;

public interface IapOrderStatusReader {
    String REFUNDED = "REFUNDED";

    String CHECK_OFF = "CHECK_OFF";

    boolean enabled();

    IapOrderStatus read(String orderId);

    record IapOrderStatus(String orderId, String status, String sku, String statusDeterminedAt, String reason, boolean checked) {
        public boolean refunded() {
            return checked && REFUNDED.equals(status);
        }
    }
}
