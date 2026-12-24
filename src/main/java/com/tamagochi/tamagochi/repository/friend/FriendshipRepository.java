package com.tamagochi.tamagochi.repository.friend;

import com.tamagochi.tamagochi.domain.friend.Friendship;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface FriendshipRepository extends JpaRepository<Friendship, Long> {
    List<Friendship> findByUserIdOrderByIdDesc(Long userId);

    boolean existsByUserIdAndFriendUserId(Long userId, Long friendUserId);

    long countByUserId(Long userId);

    @Transactional
    long deleteByUserIdAndFriendUserId(Long userId, Long friendUserId);

    @Transactional
    long deleteByUserIdOrFriendUserId(Long userId, Long friendUserId);
}
