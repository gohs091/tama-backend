package com.tamagochi.tamagochi.repository.sticker;

import com.tamagochi.tamagochi.domain.sticker.StickerScrollClaim;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** 받은 두루마리 보상 (사람 · 보상마다 한 줄) */
public interface StickerScrollClaimRepository extends JpaRepository<StickerScrollClaim, Long> {

    List<StickerScrollClaim> findByUserId(Long userId);

    boolean existsByUserIdAndRewardId(Long userId, String rewardId);
}
