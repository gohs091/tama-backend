package com.tamagochi.tamagochi.repository.owndoodle;

import com.tamagochi.tamagochi.domain.owndoodle.OwnDoodle;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface OwnDoodleRepository extends JpaRepository<OwnDoodle, Long> {

    /** 그 사람이 값을 내고 그린 끄적이들 (새것부터) */
    List<OwnDoodle> findByUserIdOrderByIdDesc(Long userId);

    long countByUserId(Long userId);

    Optional<OwnDoodle> findByUserIdAndRequestId(Long userId, String requestId);

    Optional<OwnDoodle> findByPublicId(String publicId);

    /** 그때 뒤로 맡긴 알 가운데 낙서 옆모습이 그려진(깨어난) 것들 */
    List<OwnDoodle> findByCreatedAtAfterAndBabyKeyIsNotNull(java.time.LocalDateTime since);
}
