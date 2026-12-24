package com.tamagochi.tamagochi.repository.economy;

import com.tamagochi.tamagochi.domain.economy.DailyPlay;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface DailyPlayRepository extends JpaRepository<DailyPlay, Long> {

    Optional<DailyPlay> findByUserIdAndPlayDate(Long userId, LocalDate playDate);

    List<DailyPlay> findByUserIdAndPlayDateBetween(Long userId, LocalDate from, LocalDate to);

    @Transactional
    @Modifying
    @Query(value = "insert into daily_play (user_id, play_date, hunts, spars, cares, created_at, updated_at) "
            + "values (:userId, :day, :n, 0, 0, :now, :now) on duplicate key update hunts = hunts + :n, updated_at = :now", nativeQuery = true)
    int bumpHunts(@Param("userId") Long userId, @Param("day") LocalDate day, @Param("n") int n, @Param("now") LocalDateTime now);

    @Transactional
    @Modifying
    @Query(value = "insert into daily_play (user_id, play_date, hunts, spars, cares, created_at, updated_at) "
            + "values (:userId, :day, 0, :n, 0, :now, :now) on duplicate key update spars = spars + :n, updated_at = :now", nativeQuery = true)
    int bumpSpars(@Param("userId") Long userId, @Param("day") LocalDate day, @Param("n") int n, @Param("now") LocalDateTime now);

    @Transactional
    @Modifying
    @Query(value = "insert into daily_play (user_id, play_date, hunts, spars, cares, created_at, updated_at) "
            + "values (:userId, :day, 0, 0, :n, :now, :now) on duplicate key update cares = cares + :n, updated_at = :now", nativeQuery = true)
    int bumpCares(@Param("userId") Long userId, @Param("day") LocalDate day, @Param("n") int n, @Param("now") LocalDateTime now);

    @Transactional
    @Modifying
    @Query(value = "insert ignore into daily_play (user_id, play_date, hunts, spars, cares, created_at, updated_at) "
            + "values (:userId, :day, 0, 0, 0, :now, :now)", nativeQuery = true)
    int open(@Param("userId") Long userId, @Param("day") LocalDate day, @Param("now") LocalDateTime now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from DailyPlay d where d.userId = :userId and d.playDate = :day")
    Optional<DailyPlay> lock(@Param("userId") Long userId, @Param("day") LocalDate day);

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
