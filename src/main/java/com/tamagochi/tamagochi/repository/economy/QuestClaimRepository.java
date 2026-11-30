package com.tamagochi.tamagochi.repository.economy;

import com.tamagochi.tamagochi.domain.economy.QuestClaim;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/** 받은 잉크 퀘스트. 줄은 INSERT IGNORE 로만 만든다: 같은 퀘스트 · 같은 기간은 한 줄뿐이고, 바뀐 줄 수로 내가 받았는지 안다 */
public interface QuestClaimRepository extends JpaRepository<QuestClaim, Long> {

    List<QuestClaim> findByUserIdAndPeriodIn(Long userId, Collection<String> periods);

    @Transactional
    @Modifying
    @Query(value = "insert ignore into quest_claim (user_id, quest_id, period, ink, created_at) "
            + "values (:userId, :questId, :period, :ink, :now)", nativeQuery = true)
    int claim(@Param("userId") Long userId, @Param("questId") String questId, @Param("period") String period,
              @Param("ink") int ink, @Param("now") LocalDateTime now);
}
