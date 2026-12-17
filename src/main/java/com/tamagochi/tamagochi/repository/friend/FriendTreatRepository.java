package com.tamagochi.tamagochi.repository.friend;

import com.tamagochi.tamagochi.domain.friend.FriendTreat;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface FriendTreatRepository extends JpaRepository<FriendTreat, Long> {

    Optional<FriendTreat> findByGiverIdAndReceiverIdAndDay(Long giverId, Long receiverId, LocalDate day);

    /** 오늘 내가 친구들에게 준 것 (남은 횟수를 셀 때) */
    List<FriendTreat> findByGiverIdAndDay(Long giverId, LocalDate day);

    /** 내가 받았는데 아직 못 본 것 */
    List<FriendTreat> findByReceiverIdAndSeenFalse(Long receiverId);

    /** 탈퇴: 내가 준 것과 받은 것을 모두 지운다 */
    @Transactional
    long deleteByGiverIdOrReceiverId(Long giverId, Long receiverId);
}
