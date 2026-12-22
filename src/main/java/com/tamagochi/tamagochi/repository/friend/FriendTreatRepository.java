package com.tamagochi.tamagochi.repository.friend;

import com.tamagochi.tamagochi.domain.friend.FriendTreat;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface FriendTreatRepository extends JpaRepository<FriendTreat, Long> {

    Optional<FriendTreat> findByGiverIdAndReceiverIdAndDay(Long giverId, Long receiverId, LocalDate day);

    List<FriendTreat> findByGiverIdAndDay(Long giverId, LocalDate day);

    List<FriendTreat> findByReceiverIdAndSeenFalse(Long receiverId);

    @Transactional
    long deleteByGiverIdOrReceiverId(Long giverId, Long receiverId);
}
