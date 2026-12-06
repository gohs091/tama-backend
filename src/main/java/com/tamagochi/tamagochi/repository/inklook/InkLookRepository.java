package com.tamagochi.tamagochi.repository.inklook;

import com.tamagochi.tamagochi.domain.inklook.InkLook;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface InkLookRepository extends JpaRepository<InkLook, Long> {

    /** 그 사람의 그 끄적이 · 그 단계 · 그 잉크의 모습 (한 벌뿐이다) */
    Optional<InkLook> findByUserIdAndOwnerKeyAndStageAndInkId(Long userId, String ownerKey, String stage, String inkId);

    Optional<InkLook> findByPublicId(String publicId);
}
