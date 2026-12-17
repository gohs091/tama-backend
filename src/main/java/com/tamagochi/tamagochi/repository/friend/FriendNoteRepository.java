package com.tamagochi.tamagochi.repository.friend;

import com.tamagochi.tamagochi.domain.friend.FriendNote;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

public interface FriendNoteRepository extends JpaRepository<FriendNote, Long> {

    Optional<FriendNote> findByFromUserIdAndToUserId(Long fromUserId, Long toUserId);

    /** 친구들이 나에게 남긴 한마디 */
    List<FriendNote> findByToUserId(Long toUserId);

    /** 친구 끊기: 한 방향. 두 방향을 따로 부른다 */
    @Transactional
    long deleteByFromUserIdAndToUserId(Long fromUserId, Long toUserId);

    /** 탈퇴: 내가 남긴 것과 받은 것을 모두 지운다 */
    @Transactional
    long deleteByFromUserIdOrToUserId(Long fromUserId, Long toUserId);
}
