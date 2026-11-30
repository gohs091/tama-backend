package com.tamagochi.tamagochi.repository.sticker;

import com.tamagochi.tamagochi.domain.sticker.StickerPackCard;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StickerPackCardRepository extends JpaRepository<StickerPackCard, Long> {

    List<StickerPackCard> findByUserIdOrderByIdAsc(Long userId);
}
