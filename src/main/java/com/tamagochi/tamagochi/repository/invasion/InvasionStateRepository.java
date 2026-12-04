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

    /** 침공이 곧 오는 사람들 (기다리는 중이고, 다음 침공 시각이 from ~ to 사이): 알람을 보낼 후보 */
    @Query("select s from InvasionState s where s.phase = 'WAIT' and s.fightJson is null and s.nextAt > :from and s.nextAt <= :to")
    List<InvasionState> findSoon(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** 침공의 모든 일은 이 줄을 잠그고 한다 (한 사람의 일은 차례로: 맞서기 · 끝내기 · 고르기가 겹쳐 와도 한 번씩만) */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from InvasionState s where s.userId = :userId")
    Optional<InvasionState> lockByUserId(@Param("userId") Long userId);
}
