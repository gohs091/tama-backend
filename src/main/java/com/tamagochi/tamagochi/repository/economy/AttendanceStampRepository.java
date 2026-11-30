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

/** 출석 도장. 줄은 INSERT IGNORE 로만 만든다: 같은 날 두 번 와도(연타 · 두 기기) 한 줄만 남고, 바뀐 줄 수로 내가 찍었는지 안다 */
public interface AttendanceStampRepository extends JpaRepository<AttendanceStamp, Long> {

    /** 그 유저의 가장 늦은 도장 */
    Optional<AttendanceStamp> findFirstByUserIdOrderByStampDateDesc(Long userId);

    long countByUserIdAndStampDateBetween(Long userId, LocalDate from, LocalDate to);

    @Transactional
    @Modifying
    @Query(value = "insert ignore into attendance_stamp (user_id, stamp_date, slot, streak, ink, bonus, card_version, created_at) "
            + "values (:userId, :day, :slot, :streak, :ink, :bonus, :version, :now)", nativeQuery = true)
    int stamp(@Param("userId") Long userId, @Param("day") LocalDate day, @Param("slot") int slot, @Param("streak") int streak,
              @Param("ink") int ink, @Param("bonus") int bonus, @Param("version") int version, @Param("now") LocalDateTime now);
}
