package com.tamagochi.tamagochi.repository.friend;

import com.tamagochi.tamagochi.domain.friend.Friendship;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface FriendshipRepository extends JpaRepository<Friendship, Long> {

    /** 내 친구들 (새로 맺은 순서) */
    List<Friendship> findByUserIdOrderByIdDesc(Long userId);

    boolean existsByUserIdAndFriendUserId(Long userId, Long friendUserId);

    long countByUserId(Long userId);

    /** 친구 끊기: 한 방향. 두 방향을 따로 부른다 */
    @Transactional
    long deleteByUserIdAndFriendUserId(Long userId, Long friendUserId);

    /** 탈퇴: 내가 든 줄과 나를 든 줄을 모두 지운다 */
    @Transactional
    long deleteByUserIdOrFriendUserId(Long userId, Long friendUserId);
}
