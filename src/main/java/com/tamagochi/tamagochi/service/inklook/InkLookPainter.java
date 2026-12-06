package com.tamagochi.tamagochi.service.inklook;

/**
 * 잉크를 바른 모습을 그리는 일: 앞 단계의 옆모습과 잉크에서 그 단계의 옆모습 · 뒷모습 · 큰 그림(InkLook.SLOTS)을 그려 저장소에 올린다.
 * 오래 걸리는 일이라 부른 쪽을 붙잡지 않고 따로 돈다. 한 장을 올릴 때마다 InkLookService.painted 로, 다 그리면 finished, 멈추면 failed 로 알린다.
 * 다시 불리면 이미 있는 그림은 건너뛴다. 그림 모델을 부르는 일은 값을 받은 뒤에만 한다.
 */
public interface InkLookPainter {

    /** 지금 그릴 수 있나 (그림 모델 · 저장소가 준비됐나). 아니면 값을 받지 않는다 */
    boolean ready();

    /** 그 모습의 없는 그림을 그린다 (따로 도는 일로) */
    void paint(String lookPublicId);
}
