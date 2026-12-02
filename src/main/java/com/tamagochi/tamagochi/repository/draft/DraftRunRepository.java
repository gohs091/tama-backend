package com.tamagochi.tamagochi.repository.draft;

import com.tamagochi.tamagochi.domain.draft.DraftRun;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DraftRunRepository extends JpaRepository<DraftRun, Long> {

    /** 고르기 · 판 열기 · 수 · 보상은 런 줄을 잠그고 한다 (한 런의 일은 차례로) */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from DraftRun r where r.id = :id")
    Optional<DraftRun> lockById(@Param("id") Long id);

    long countByUserIdAndRunDate(Long userId, LocalDate runDate);

    /** 이 사람의 끝나지 않은 런 (가장 최근 것부터) */
    List<DraftRun> findByUserIdAndStatusNotOrderByIdDesc(Long userId, String status);

    /** 이 사람의 가장 최근에 끝난 런 */
    Optional<DraftRun> findFirstByUserIdAndStatusOrderByFinishedAtDescIdDesc(Long userId, String status);

    /**
     * 상대 후보: from 뒤에 가방을 마친 다른 사람의 런 (만난 런 빼고), 승수가 wins 에 가까운 차례.
     * 같은 거리 안에서는 부르는 쪽이 운으로 고른다
     */
    @Query("select r from DraftRun r where r.bagDoneAt >= :from and r.bagDoneAt <= :to and r.bagInput is not null and r.userId <> :userId and r.id not in :met " +
            "order by abs(r.wins - :wins) asc, r.id asc")
    List<DraftRun> foes(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to, @Param("userId") Long userId, @Param("met") Collection<Long> met,
                        @Param("wins") int wins, Pageable page);
}
