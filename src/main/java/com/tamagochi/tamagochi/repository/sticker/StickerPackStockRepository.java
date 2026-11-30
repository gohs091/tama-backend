package com.tamagochi.tamagochi.repository.sticker;

import com.tamagochi.tamagochi.domain.sticker.StickerPackStock;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface StickerPackStockRepository extends JpaRepository<StickerPackStock, Long> {

    List<StickerPackStock> findByUserId(Long userId);

    Optional<StickerPackStock> findByUserIdAndPackId(Long userId, String packId);
}
