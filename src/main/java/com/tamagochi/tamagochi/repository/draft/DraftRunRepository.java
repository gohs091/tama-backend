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
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from DraftRun r where r.id = :id")
    Optional<DraftRun> lockById(@Param("id") Long id);

    long countByUserIdAndRunDate(Long userId, LocalDate runDate);

    List<DraftRun> findByUserIdAndStatusNotOrderByIdDesc(Long userId, String status);

    Optional<DraftRun> findFirstByUserIdAndStatusOrderByFinishedAtDescIdDesc(Long userId, String status);

    @Query("select r from DraftRun r where r.bagDoneAt >= :from and r.bagDoneAt <= :to and r.bagInput is not null and r.userId <> :userId and r.id not in :met " +
            "order by abs(r.wins - :wins) asc, r.id asc")
    List<DraftRun> foes(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to, @Param("userId") Long userId, @Param("met") Collection<Long> met,
                        @Param("wins") int wins, Pageable page);
}
