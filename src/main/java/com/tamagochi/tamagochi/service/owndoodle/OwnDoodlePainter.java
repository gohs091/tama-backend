package com.tamagochi.tamagochi.service.owndoodle;

/**
 * 나만의 끄적이를 그리는 일: 밑그림 한 장에서 세 단계의 옆모습 · 뒷모습 · 큰 그림(OwnDoodle.SLOTS)을 그려 저장소에 올린다.
 * 오래 걸리는 일이라(그림 아홉 장) 부른 쪽을 붙잡지 않고 따로 돈다. 한 장을 올릴 때마다 OwnDoodleService.painted 로 알리고,
 * 다 그리면 finished, 그리다 멈추면 failed 로 알린다. 다시 불리면 이미 있는 그림은 건너뛰고 없는 것만 그린다.
 * 그림 모델을 부르는 일은 값을 받은 뒤에만 한다 (2026-12-03 주인: 해 보기로 뿌리면 그만큼 돈이 나간다).
 */
public interface OwnDoodlePainter {

    /** 지금 그릴 수 있나 (그림 모델 · 저장소가 준비됐나). 아니면 값을 받지 않는다 */
    boolean ready();

    /** 그 끄적이의 없는 그림을 그린다 (따로 도는 일로) */
    void paint(String doodlePublicId);

    /** 밑그림을 무엇으로 읽었나 (한글 이름. 모르면 null). 결제 전 확인용: 그림을 만들지 않는다 */
    String read(com.tamagochi.tamagochi.service.storage.PetImage sketch);

    /** 사진에서 주인공을 읽는다 (만들 수 있는지 · 이름). 지금 읽지 못하면 null. 그림을 만들지 않는다 */
    default com.tamagochi.tamagochi.service.character.PhotoSubject readPhoto(com.tamagochi.tamagochi.service.storage.PetImage photo) {
        return null;
    }
}
