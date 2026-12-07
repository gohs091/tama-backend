package com.tamagochi.tamagochi.service.point;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** 로컬 개발 · 테스트 전용: 토스에 묻지 않고 "확인 꺼짐"이라고만 답한다. 운영에서는 tamagotchi.iap.verify=toss 로 둬야 한다. */
@Component
@ConditionalOnProperty(name = "tamagotchi.iap.verify", havingValue = "skip")
public class SkipIapOrderStatusReader implements IapOrderStatusReader {

    static final String REASON = "확인 꺼짐: 이 서버는 토스에 주문 상태를 묻지 않아요 (tamagotchi.iap.verify=skip)";

    @Override
    public boolean enabled() {
        return false;
    }

    @Override
    public IapOrderStatus read(String orderId) {
        return new IapOrderStatus(orderId, CHECK_OFF, null, null, REASON, false);
    }
}
