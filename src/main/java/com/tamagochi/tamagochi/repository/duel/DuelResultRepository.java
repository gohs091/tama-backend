package com.tamagochi.tamagochi.repository.duel;

import com.tamagochi.tamagochi.domain.duel.DuelResult;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface DuelResultRepository extends JpaRepository<DuelResult, Long> {

    List<DuelResult> findByUserIdOrderByIdAsc(Long userId);

    long countByUserIdAndCreatedAtGreaterThanEqual(Long userId, LocalDateTime from);
}
