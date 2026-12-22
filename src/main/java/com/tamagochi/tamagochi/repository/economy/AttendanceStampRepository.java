package com.tamagochi.tamagochi.repository.economy;

import com.tamagochi.tamagochi.domain.economy.AttendanceStamp;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

public interface AttendanceStampRepository extends JpaRepository<AttendanceStamp, Long> {
    Optional<AttendanceStamp> findFirstByUserIdOrderByStampDateDesc(Long userId);

    long countByUserIdAndStampDateBetween(Long userId, LocalDate from, LocalDate to);

    @Transactional
    @Modifying
    @Query(value = "insert ignore into attendance_stamp (user_id, stamp_date, slot, streak, ink, bonus, card_version, created_at) "
            + "values (:userId, :day, :slot, :streak, :ink, :bonus, :version, :now)", nativeQuery = true)
    int stamp(@Param("userId") Long userId, @Param("day") LocalDate day, @Param("slot") int slot, @Param("streak") int streak,
              @Param("ink") int ink, @Param("bonus") int bonus, @Param("version") int version, @Param("now") LocalDateTime now);
}
