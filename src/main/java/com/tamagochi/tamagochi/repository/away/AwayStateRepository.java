package com.tamagochi.tamagochi.repository.away;

import com.tamagochi.tamagochi.domain.away.AwayState;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface AwayStateRepository extends JpaRepository<AwayState, Long> {

    boolean existsByUserId(Long userId);

    /** 하루 이야기의 일은 이 줄을 잠그고 한다 (같은 사람의 요청이 겹쳐도 그날의 이야기는 한 번만 만들고, 카드는 한 번만 준다) */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from AwayState s where s.userId = :userId")
    Optional<AwayState> lockByUserId(@Param("userId") Long userId);

    /** 탈퇴: 하루 이야기를 지운다 */
    long deleteByUserId(Long userId);
}
