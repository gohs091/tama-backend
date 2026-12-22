package com.tamagochi.tamagochi.service.promotion;

import com.tamagochi.tamagochi.domain.promotion.PromotionGrant;
import com.tamagochi.tamagochi.domain.promotion.PromotionGrantStatus;
import com.tamagochi.tamagochi.domain.promotion.PromotionRecordedEvent;
import com.tamagochi.tamagochi.domain.promotion.PromotionInfo;
import com.tamagochi.tamagochi.domain.promotion.PromotionOutcome;
import com.tamagochi.tamagochi.domain.promotion.PromotionRules;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.promotion.PromotionGrantRepository;
import jakarta.transaction.Transactional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;

@Service
@Slf4j
public class PromotionService {
    public enum Mode { OFF, RECORD, GRANT }

    private final PromotionGrantRepository repository;
    private final Clock clock;
    private final ApplicationEventPublisher events;
    private final Mode mode;

    public PromotionService(PromotionGrantRepository repository, Clock clock, ApplicationEventPublisher events,
                            @Value("${tamagotchi.promotion.mode:off}") String mode) {
        this.repository = repository;
        this.clock = clock;
        this.events = events;
        this.mode = switch (mode == null ? "" : mode.trim().toLowerCase()) {
            case "record" -> Mode.RECORD;
            case "grant" -> Mode.GRANT;
            default -> Mode.OFF;
        };
    }

    public boolean isEnabled() {
        return mode != Mode.OFF;
    }

    static final LocalDate TEST_GRANT_DATE = LocalDate.of(1970, 1, 1);

    @Transactional
    public PromotionGrant recordTest(User user, int amount) {
        return repository.save(new PromotionGrant(user, "admin-test-" + PromotionGrant.shortRandomId(),
                TEST_GRANT_DATE, 0, 0, amount));
    }

    @Transactional
    public PromotionGrant recordEvolutionTest(User user, int amount) {
        return repository.save(PromotionGrant.evolutionTest(user, TEST_GRANT_DATE, amount));
    }

    public PromotionInfo info(User user) {
        int remaining = 0;
        if (isEnabled()) {
            long used = repository.countByUserIdAndGrantDateAndStatusNot(user.getId(), LocalDate.now(clock), PromotionGrantStatus.FAILED);
            remaining = (int) Math.max(0, PromotionRules.DAILY_LIMIT - used);
        }
        return PromotionInfo.builder()
                .enabled(isEnabled())
                .dailyLimit(PromotionRules.DAILY_LIMIT)
                .remainingToday(remaining)
                .maxCountedTaps(PromotionRules.MAX_COUNTED_TAPS)
                .tiers(PromotionRules.tiers())
                .build();
    }

    @Transactional
    public PromotionOutcome evaluate(User user, String trainingSessionId, int clickCount) {
        if (!isEnabled()) return null;

        LocalDate today = LocalDate.now(clock);
        long usedToday = repository.countByUserIdAndGrantDateAndStatusNot(user.getId(), today, PromotionGrantStatus.FAILED);
        int remaining = (int) Math.max(0, PromotionRules.DAILY_LIMIT - usedToday);

        int tier = PromotionRules.tierForTaps(clickCount);
        if (tier == 0) {
            return outcome(PromotionOutcome.Result.BELOW_TIER, 0, 0, remaining);
        }
        if (remaining == 0) {
            return outcome(PromotionOutcome.Result.DAILY_LIMIT, tier, 0, 0);
        }

        int amount = PromotionRules.amountForTier(tier);
        PromotionGrant grant = repository.save(new PromotionGrant(user, trainingSessionId, today, clickCount, tier, amount));
        if (mode == Mode.GRANT) {
            events.publishEvent(new PromotionRecordedEvent(grant.getId()));
        }
        log.info("프로모션 대상 기록 - userId: {}, taps: {}, tier: {}, amount: {}", user.getId(), clickCount, tier, amount);
        return outcome(PromotionOutcome.Result.RECORDED, tier, amount, remaining - 1);
    }

    private static PromotionOutcome outcome(PromotionOutcome.Result result, int tier, int amount, int remaining) {
        return PromotionOutcome.builder().result(result).tier(tier).amount(amount).remainingToday(remaining).build();
    }
}
