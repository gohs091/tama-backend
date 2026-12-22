package com.tamagochi.tamagochi.repository.owndoodle;

import com.tamagochi.tamagochi.domain.owndoodle.OwnDoodle;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface OwnDoodleRepository extends JpaRepository<OwnDoodle, Long> {
    List<OwnDoodle> findByUserIdOrderByIdDesc(Long userId);

    long countByUserId(Long userId);

    Optional<OwnDoodle> findByUserIdAndRequestId(Long userId, String requestId);

    Optional<OwnDoodle> findByPublicId(String publicId);

    List<OwnDoodle> findByCreatedAtAfterAndBabyKeyIsNotNull(java.time.LocalDateTime since);
}
