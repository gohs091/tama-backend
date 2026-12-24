package com.tamagochi.tamagochi.repository.friend;

import com.tamagochi.tamagochi.domain.friend.FriendNote;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

public interface FriendNoteRepository extends JpaRepository<FriendNote, Long> {

    Optional<FriendNote> findByFromUserIdAndToUserId(Long fromUserId, Long toUserId);

    List<FriendNote> findByToUserId(Long toUserId);

    @Transactional
    long deleteByFromUserIdAndToUserId(Long fromUserId, Long toUserId);

    @Transactional
    long deleteByFromUserIdOrToUserId(Long fromUserId, Long toUserId);
}
