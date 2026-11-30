package com.tamagochi.tamagochi.repository.sticker;

import com.tamagochi.tamagochi.domain.sticker.PackGrantReason;
import com.tamagochi.tamagochi.domain.sticker.StickerPackGrant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface StickerPackGrantRepository extends JpaRepository<StickerPackGrant, Long> {

    /** 하루 상한: 이 사람이 이 까닭으로 since 부터 받은 쿠폰 기록 수 */
    long countByUserIdAndReasonAndCreatedAtGreaterThanEqual(Long userId, PackGrantReason reason, Instant since);

    boolean existsByRef(String ref);

    List<StickerPackGrant> findByUserIdOrderByIdAsc(Long userId);
}
