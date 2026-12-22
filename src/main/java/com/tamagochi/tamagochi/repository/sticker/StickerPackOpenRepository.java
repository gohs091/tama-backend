package com.tamagochi.tamagochi.repository.sticker;

import com.tamagochi.tamagochi.domain.sticker.PackPay;
import com.tamagochi.tamagochi.domain.sticker.StickerPackOpen;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface StickerPackOpenRepository extends JpaRepository<StickerPackOpen, Long> {
    List<StickerPackOpen> findByUserIdAndRequestIdOrderBySeqAsc(Long userId, String requestId);

    long countByUserIdAndPayAndCreatedAtGreaterThanEqual(Long userId, PackPay pay, Instant since);

    long countByUserIdAndPackIdAndPayAndCreatedAtGreaterThanEqual(Long userId, String packId, PackPay pay, Instant since);

    List<StickerPackOpen> findByUserIdOrderByIdAsc(Long userId);
}
