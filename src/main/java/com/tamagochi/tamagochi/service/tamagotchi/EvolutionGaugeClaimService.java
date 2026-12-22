package com.tamagochi.tamagochi.service.tamagotchi;

import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class EvolutionGaugeClaimService {

    private final TamagotchiRepository tamagotchiRepository;
    private final com.tamagochi.tamagochi.service.usage.UsageRecorder usageRecorder;
    private final PetFormRecorder petFormRecorder;
    private final EvolutionInk evolutionInk;

    @Transactional
    public Tamagotchi claim(User user) {
        Tamagotchi tamagotchi = tamagotchiRepository.findActiveByUserId(user.getId())
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));
        if (tamagotchi.isDead()) {
            throw new IllegalStateException("다마고치가 죽었어요.");
        }
        int pending = tamagotchi.pendingExp();
        if (pending <= 0) {
            throw new IllegalStateException("받을 경험치가 없어요.");
        }
        com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage stageBefore = tamagotchi.getEvolutionStage();
        evolutionInk.gate(user, tamagotchi);
        int levelsUp = tamagotchi.claimExp();
        evolutionInk.grown(tamagotchi);
        usageRecorder.stageChanged(user.getId(), tamagotchi, stageBefore);
        petFormRecorder.record(user.getId(), tamagotchi);
        log.info("경험치 받기 - userId: {}, exp: +{}, levelUp: {}, level: {}", user.getId(), pending, levelsUp, tamagotchi.level());
        return tamagotchi;
    }
}
