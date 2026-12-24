package com.tamagochi.tamagochi.repository.usage;

import com.tamagochi.tamagochi.domain.usage.PlazaVisit;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface PlazaVisitRepository extends JpaRepository<PlazaVisit, Long> {

    List<PlazaVisit> findByUserIdOrderByIdAsc(Long userId);

    @Query("select v.userId from PlazaVisit v where v.enteredAt >= :since and v.userId <> :me group by v.userId order by max(v.enteredAt) desc")
    List<Long> recentVisitors(@Param("me") Long me, @Param("since") LocalDateTime since, Pageable page);

    long deleteByUserId(Long userId);
}
