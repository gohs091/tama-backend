package com.tamagochi.tamagochi.repository.plaza;

import com.tamagochi.tamagochi.domain.plaza.PlazaBlock;
import org.springframework.data.jpa.repository.JpaRepository;

import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface PlazaBlockRepository extends JpaRepository<PlazaBlock, Long> {
    List<PlazaBlock> findByUserId(Long userId);

    /** 탈퇴: 내가 차단한 것과 나를 차단한 것을 모두 지운다 */
    long deleteByUserIdOrBlockedUserId(Long userId, Long blockedUserId);

    boolean existsByUserIdAndBlockedUserId(Long userId, Long blockedUserId);

    @Transactional
    long deleteByUserIdAndBlockedUserId(Long userId, Long blockedUserId);
}
