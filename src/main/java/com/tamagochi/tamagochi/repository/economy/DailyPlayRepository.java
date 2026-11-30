package com.tamagochi.tamagochi.repository.economy;

import com.tamagochi.tamagochi.domain.economy.DailyPlay;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 하루 칸. 줄은 INSERT IGNORE 로만 만들고, 숫자는 "칸 = 칸 + n" UPDATE 로만 올린다 (StarterQuestProgressRepository 와 같은 방식).
 * 사냥 스레드와 요청 스레드가 같은 줄을 같이 올려도 잃지 않는다.
 */
public interface DailyPlayRepository extends JpaRepository<DailyPlay, Long> {

    Optional<DailyPlay> findByUserIdAndPlayDate(Long userId, LocalDate playDate);

    List<DailyPlay> findByUserIdAndPlayDateBetween(Long userId, LocalDate from, LocalDate to);

    @Transactional
    @Modifying
    @Query(value = "insert ignore into daily_play (user_id, play_date, hunts, spars, cares, created_at, updated_at) "
            + "values (:userId, :day, 0, 0, 0, :now, :now)", nativeQuery = true)
    int open(@Param("userId") Long userId, @Param("day") LocalDate day, @Param("now") LocalDateTime now);

    @Transactional
    @Modifying
    @Query(value = "update daily_play set hunts = hunts + :n, updated_at = :now where user_id = :userId and play_date = :day", nativeQuery = true)
    int addHunts(@Param("userId") Long userId, @Param("day") LocalDate day, @Param("n") int n, @Param("now") LocalDateTime now);

    @Transactional
    @Modifying
    @Query(value = "update daily_play set spars = spars + :n, updated_at = :now where user_id = :userId and play_date = :day", nativeQuery = true)
    int addSpars(@Param("userId") Long userId, @Param("day") LocalDate day, @Param("n") int n, @Param("now") LocalDateTime now);

    @Transactional
    @Modifying
    @Query(value = "update daily_play set cares = cares + :n, updated_at = :now where user_id = :userId and play_date = :day", nativeQuery = true)
    int addCares(@Param("userId") Long userId, @Param("day") LocalDate day, @Param("n") int n, @Param("now") LocalDateTime now);

    @Query(value = "select hunts from daily_play where user_id = :userId and play_date = :day", nativeQuery = true)
    Integer hunts(@Param("userId") Long userId, @Param("day") LocalDate day);

    @Query(value = "select spars from daily_play where user_id = :userId and play_date = :day", nativeQuery = true)
    Integer spars(@Param("userId") Long userId, @Param("day") LocalDate day);
}
