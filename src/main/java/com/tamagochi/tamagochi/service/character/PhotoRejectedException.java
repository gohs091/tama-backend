package com.tamagochi.tamagochi.service.character;

/**
 * 이 사진으로는 끄적이를 만들지 않는다 (사람이 주인공이다 · 주인공이 없다 · 부적절하다).
 * 그린 그림이 부적절할 때도 이것을 쓴다 (reason "unsafe": DoodleSubjectService.parse).
 * 다시 그려도 같은 답이라, 그리는 쪽은 이것을 받으면 다시 그리지 않고 그 끄적이를 치운다 (OwnDoodleService.failed).
 */
public class PhotoRejectedException extends IllegalStateException {

    /** 실패 까닭 글의 머리: OwnDoodleService 가 이 머리로 거절을 알아본다 */
    public static final String PREFIX = "PHOTO_REJECTED:";

    private final String reason;

    public PhotoRejectedException(String reason) {
        super(PREFIX + (reason == null ? "no_subject" : reason));
        this.reason = reason == null ? "no_subject" : reason;
    }

    public String reason() {
        return reason;
    }
}
