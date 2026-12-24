package com.tamagochi.tamagochi.repository.economy;

import com.tamagochi.tamagochi.domain.economy.RoundChallengeRun;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Optional;

public interface RoundChallengeRunRepository extends JpaRepository<RoundChallengeRun, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from RoundChallengeRun r where r.id = :id and r.userId = :userId")
    Optional<RoundChallengeRun> lockMine(@Param("id") String id, @Param("userId") Long userId);

    int countByUserIdAndAdBonusDate(Long userId, LocalDate adBonusDate);

    Optional<RoundChallengeRun> findByIdAndUserId(String id, Long userId);

    @Query("select coalesce(sum(case when r.paidDate is null then r.granted else r.paidOnDate end), 0) from RoundChallengeRun r "
            + "where r.userId = :userId and (r.paidDate = :day or (r.paidDate is null and r.finishDate = :day))")
    long grantedOn(@Param("userId") Long userId, @Param("day") LocalDate day);
}
