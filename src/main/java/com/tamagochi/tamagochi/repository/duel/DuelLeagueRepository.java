package com.tamagochi.tamagochi.repository.duel;

import com.tamagochi.tamagochi.domain.duel.DuelLeague;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface DuelLeagueRepository extends JpaRepository<DuelLeague, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from DuelLeague l where l.id = :id")
    Optional<DuelLeague> lockById(@Param("id") Long id);

    List<DuelLeague> findByLeagueDayOrderByRoundNoAsc(LocalDate leagueDay);

    List<DuelLeague> findByStatusOrderByIdAsc(String status);

    Optional<DuelLeague> findFirstByStatusOrderByFinishedAtDescIdDesc(String status);

    List<DuelLeague> findByPrizeStateOrderByIdAsc(String prizeState);
}
