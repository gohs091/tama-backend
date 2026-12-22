package com.tamagochi.tamagochi.repository.inklook;

import com.tamagochi.tamagochi.domain.inklook.InkLook;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface InkLookRepository extends JpaRepository<InkLook, Long> {
    Optional<InkLook> findByUserIdAndOwnerKeyAndStageAndInkId(Long userId, String ownerKey, String stage, String inkId);

    Optional<InkLook> findByPublicId(String publicId);

    java.util.List<InkLook> findByUserId(Long userId);
}
