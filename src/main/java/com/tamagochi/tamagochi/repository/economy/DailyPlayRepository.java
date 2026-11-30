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
 * 하루 칸. 엔티티를 읽어 고치지 않고 쿼리로만 올린다 ("칸 = 칸 + n"). 사냥 스레드와 요청 스레드가 같은 줄을 같이 올려도 잃지 않는다.
 * addHunts · addSpars · addCares 는 줄이 있을 때만 올린다 (테스트가 하루 칸을 미리 채울 때 쓴다).
 */
public interface DailyPlayRepository extends JpaRepository<DailyPlay, Long> {

    Optional<DailyPlay> findByUserIdAndPlayDate(Long userId, LocalDate playDate);

    List<DailyPlay> findByUserIdAndPlayDateBetween(Long userId, LocalDate from, LocalDate to);

    /*
     * 올리기는 한 문장(INSERT … ON DUPLICATE KEY UPDATE)이다. "UPDATE 가 0줄이면 INSERT" 로 나누면 MySQL(REPEATABLE READ)에서
     * 그날 첫 사냥 · 스파링이 겹친 두 유저가 빈 구간의 갭 잠금을 서로 잡고 INSERT 에서 교착될 수 있다.
     * 한 문장이면 줄이 있을 때는 그 줄의 X 잠금 하나, 없을 때는 INSERT 하나다.
     */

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

    /** 빈 줄을 만든다 (테스트가 하루 칸을 미리 채울 때 쓴다) */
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
