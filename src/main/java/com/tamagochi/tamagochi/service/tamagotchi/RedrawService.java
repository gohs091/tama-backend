package com.tamagochi.tamagochi.service.tamagotchi;

import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;

@Service
@RequiredArgsConstructor
public class RedrawService {

    private final TamagotchiRepository tamagotchiRepository;
    private final Clock clock;
    private final com.tamagochi.tamagochi.service.tower.ExpeditionGuard expeditionGuard;
    private final com.tamagochi.tamagochi.service.usage.UsageRecorder usageRecorder;

    public record Status(int left, int max) {}

    @Transactional
    public Status status(User user) {
        return new Status(pet(user).redrawsLeft(LocalDate.now(clock)), Tamagotchi.REDRAWS_PER_DAY);
    }

    @Transactional
    public Status redraw(User user) {
        Tamagotchi pet = pet(user);
        expeditionGuard.requireHomeToRestart(user, pet.isDead());
        java.time.LocalDateTime now = java.time.LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        String oldPublicId = pet.getPublicId();
        com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage oldStage = pet.getEvolutionStage();
        pet.redraw(today, now);
        usageRecorder.petEvent(user.getId(), oldPublicId, com.tamagochi.tamagochi.domain.usage.PetEventType.REDRAW, oldStage, null);
        return new Status(pet.redrawsLeft(today), Tamagotchi.REDRAWS_PER_DAY);
    }

    public Status candidateStatus(User user) {
        return new Status(0, 0);
    }

    public Status candidateRedraw(User user) {
        throw new IllegalStateException("진화한 모습은 다시 그릴 수 없어요.");
    }

    private Tamagotchi pet(User user) {
        return tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));
    }
}
