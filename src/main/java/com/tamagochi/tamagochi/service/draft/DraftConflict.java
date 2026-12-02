package com.tamagochi.tamagochi.service.draft;

import lombok.Getter;

/**
 * 409 로 답할 거절 (PICK_MISMATCH · MOVE_MISMATCH · NO_FOE): code · message 와 함께 지금 상태(run 또는 game)를 싣는다.
 * DraftController 가 받아 {code, message, run | game} 으로 보낸다.
 */
@Getter
public class DraftConflict extends RuntimeException {

    private final String code;
    private final String key;
    private final transient Object state;

    public DraftConflict(String code, String message, String key, Object state) {
        super(message);
        this.code = code;
        this.key = key;
        this.state = state;
    }
}
