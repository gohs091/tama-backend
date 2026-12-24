package com.tamagochi.tamagochi.service.tower;

import com.tamagochi.tamagochi.domain.tower.TowerProgress;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.tower.TowerProgressRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
public class ExpeditionGuard {

    private final TowerProgressRepository progressRepository;
    private final Clock clock;

    public boolean onExpedition(User user) {
        return progressRepository.findByUserId(user.getId()).map(this::stillOut).orElse(false);
    }

    public void requireHomeToFeed(User user) {
        if (onExpedition(user)) {
            throw new CodedException("ON_EXPEDITION", "탑에 가 있는 동안에는 싸 간 도시락만 먹을 수 있어요.");
        }
    }

    public void requireHomeToRestart(User user, boolean petGone) {
        TowerProgress progress = progressRepository.findByUserId(user.getId()).orElse(null);
        if (progress == null || !stillOut(progress)) return;
        if (petGone) {
            progress.endExpedition();
            return;
        }
        throw new CodedException("ON_EXPEDITION", "탑에 가 있는 동안에는 할 수 없어요. 집에 돌아온 뒤에 해 주세요.");
    }

    private boolean stillOut(TowerProgress progress) {
        progress.expireIfTimedOut(LocalDateTime.now(clock));
        return progress.isOnExpedition();
    }
}
