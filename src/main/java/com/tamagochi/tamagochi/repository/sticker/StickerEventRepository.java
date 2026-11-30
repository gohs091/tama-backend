package com.tamagochi.tamagochi.repository.sticker;

import com.tamagochi.tamagochi.domain.sticker.StickerEvent;
import com.tamagochi.tamagochi.domain.sticker.StickerEventType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StickerEventRepository extends JpaRepository<StickerEvent, Long> {

    List<StickerEvent> findByUserIdOrderByIdAsc(Long userId);

    List<StickerEvent> findByUserIdAndTypeOrderByIdAsc(Long userId, StickerEventType type);
}
