package com.tamagochi.tamagochi.service.tamagotchi;

import com.tamagochi.tamagochi.domain.tamagotchi.TrainingSession;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.tamagotchi.TrainingSessionRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TrainingSessionService {

    private final TrainingSessionRepository repository;
    private final Clock clock;

    @Transactional
    public TrainingSession start(User user) {
        LocalDateTime now = LocalDateTime.now(clock);
        return repository.findFirstByUserIdAndUsedAtIsNullOrderByStartedAtDesc(user.getId())
                .filter(open -> !open.isExpired(now))
                .orElseGet(() -> repository.save(new TrainingSession(UUID.randomUUID().toString(), user, now)));
    }

    public java.util.Optional<TrainingSession> findMine(User user, String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return java.util.Optional.empty();
        return repository.findById(sessionId).filter(s -> s.getUser().getId().equals(user.getId()));
    }

    @Transactional
    public TrainingSession consume(User user, String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            throw new IllegalStateException("트레이닝을 먼저 시작해 주세요.");
        }
        TrainingSession session = repository.findById(sessionId)
                .filter(s -> s.getUser().getId().equals(user.getId()))
                .orElseThrow(() -> new IllegalStateException("트레이닝 정보를 찾을 수 없어요."));
        session.use(LocalDateTime.now(clock));
        return session;
    }
}
