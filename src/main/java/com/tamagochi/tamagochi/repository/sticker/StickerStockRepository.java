package com.tamagochi.tamagochi.repository.sticker;

import com.tamagochi.tamagochi.domain.sticker.StickerStock;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface StickerStockRepository extends JpaRepository<StickerStock, Long> {

    List<StickerStock> findByUserId(Long userId);

    Optional<StickerStock> findByUserIdAndStickerId(Long userId, String stickerId);

    /** 별가루로 바꾸기의 멱등: 이 요청으로 얻은 스티커 */
    Optional<StickerStock> findFirstByUserIdAndRef(Long userId, String ref);
}
