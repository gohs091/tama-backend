package com.tamagochi.tamagochi.service.promotion;

import com.tamagochi.tamagochi.domain.promotion.PromotionGrant;
import com.tamagochi.tamagochi.domain.promotion.PromotionGrantStatus;
import com.tamagochi.tamagochi.domain.promotion.PromotionRecordedEvent;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.promotion.PromotionGrantRepository;
import jakarta.transaction.Transactional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@Slf4j
public class EvolutionPromotionService {
    public static final Map<EvolutionStage, Integer> AMOUNTS = Map.of(EvolutionStage.CHILD, 10, EvolutionStage.ADULT, 50);
    public static final int MONTHLY_LIMIT = 4;
    private static final Set<EvolutionStage> FIRST_ONLY = Set.of(EvolutionStage.CHILD);
    private static final List<EvolutionStage> STAGES = List.of(EvolutionStage.CHILD, EvolutionStage.ADULT);

    private final PromotionGrantRepository repository;
    private final Clock clock;
    private final ApplicationEventPublisher events;
    private final String mode;

    public EvolutionPromotionService(PromotionGrantRepository repository, Clock clock, ApplicationEventPublisher events,
                                     @Value("${tamagotchi.promotion.evolution.mode:off}") String mode) {
        this.repository = repository;
        this.clock = clock;
        this.events = events;
        this.mode = mode == null ? "off" : mode.trim().toLowerCase();
    }

    public boolean isEnabled() {
        return mode.equals("record") || mode.equals("grant");
    }

    public record Reward(String stage, int amount, int remaining, boolean firstOnly) {}
    public record Info(boolean enabled, int monthlyLimit, List<Reward> rewards) {}

    public Info info(User user) {
        LocalDate today = LocalDate.now(clock);
        List<Reward> rewards = STAGES.stream()
                .map(s -> new Reward(s.name(), AMOUNTS.get(s), isEnabled() ? remaining(user, s, today) : 0, FIRST_ONLY.contains(s)))
                .toList();
        return new Info(isEnabled(), MONTHLY_LIMIT, rewards);
    }

    @Transactional
    public void onEvolved(User user, EvolutionStage stage) {
        Integer amount = AMOUNTS.get(stage);
        if (!isEnabled() || amount == null) return;
        LocalDate today = LocalDate.now(clock);
        if (remaining(user, stage, today) <= 0) {
            log.info("진화 달성 보상 횟수 소진 - userId: {}, stage: {}", user.getId(), stage);
            return;
        }
        String prefix = PromotionGrant.evolutionMonthPrefix(stage.name(), user.getId(), today);
        int seq = (int) repository.countByTrainingSessionIdStartingWith(prefix) + 1;

        PromotionGrant grant = repository.save(PromotionGrant.evolution(user, stage.name(), today, seq, amount));
        if (mode.equals("grant")) {
            events.publishEvent(new PromotionRecordedEvent(grant.getId()));
        }
        log.info("진화 달성 보상 기록 - userId: {}, stage: {}, amount: {}, 이번 달 {}번째", user.getId(), stage, amount, seq);
    }

    private int remaining(User user, EvolutionStage stage, LocalDate today) {
        if (FIRST_ONLY.contains(stage)) {
            String any = PromotionGrant.evolutionUserPrefix(stage.name(), user.getId());
            long used = repository.countByTrainingSessionIdStartingWithAndStatusNot(any, PromotionGrantStatus.FAILED);
            return used > 0 ? 0 : 1;
        }
        String prefix = PromotionGrant.evolutionMonthPrefix(stage.name(), user.getId(), today);
        long used = repository.countByTrainingSessionIdStartingWithAndStatusNot(prefix, PromotionGrantStatus.FAILED);
        return (int) Math.max(0, MONTHLY_LIMIT - used);
    }
}
