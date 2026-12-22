package com.tamagochi.tamagochi.service.point;

public interface IapOrderVerifier {
    boolean isPaid(String orderId, String sku);
}
