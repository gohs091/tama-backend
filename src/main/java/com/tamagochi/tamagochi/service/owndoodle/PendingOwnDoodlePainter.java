package com.tamagochi.tamagochi.service.owndoodle;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;

/**
 * 그리는 일이 아직 없을 때의 자리: 그릴 준비가 안 됐다고 답해서, 보관함이 값을 받지 않게 한다.
 * 진짜 그리는 일(밑그림 → 세 단계의 옆 · 뒤 · 큰 그림)이 빈으로 들어오면 이것은 만들어지지 않는다.
 */
@Component
@ConditionalOnMissingBean(value = OwnDoodlePainter.class, ignored = PendingOwnDoodlePainter.class)
public class PendingOwnDoodlePainter implements OwnDoodlePainter {

    @Override
    public boolean ready() {
        return false;
    }

    @Override
    public void paint(String doodlePublicId) {
        throw new IllegalStateException("그리는 일이 아직 없어요.");
    }
}
