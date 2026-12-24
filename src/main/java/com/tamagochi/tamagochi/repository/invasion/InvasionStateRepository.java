package com.tamagochi.tamagochi.repository.invasion;

import com.tamagochi.tamagochi.domain.invasion.InvasionState;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface InvasionStateRepository extends JpaRepository<InvasionState, Long> {

    boolean existsByUserId(Long userId);

    Optional<InvasionState> findByUserId(Long userId);

    @Query("select s from InvasionState s where s.phase = 'WAIT' and s.fightJson is null and s.nextAt > :from and s.nextAt <= :to")
    List<InvasionState> findSoon(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from InvasionState s where s.userId = :userId")
    Optional<InvasionState> lockByUserId(@Param("userId") Long userId);
}
