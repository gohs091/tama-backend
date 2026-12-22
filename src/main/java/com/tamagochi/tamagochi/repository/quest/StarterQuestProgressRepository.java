package com.tamagochi.tamagochi.repository.quest;

import com.tamagochi.tamagochi.domain.quest.StarterQuestProgress;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface StarterQuestProgressRepository extends JpaRepository<StarterQuestProgress, Long> {

    List<StarterQuestProgress> findByUserId(Long userId);

    Optional<StarterQuestProgress> findByUserIdAndQuest(Long userId, String quest);

    @Query("select count(p) from StarterQuestProgress p where p.user.id = :userId and p.quest = :quest and p.doneAt is not null")
    long countDone(@Param("userId") Long userId, @Param("quest") String quest);

    @Transactional
    @Modifying
    @Query(value = "insert ignore into starter_quest_progress (user_id, quest, done_at, claimed_at, backfilled) "
            + "values (:userId, :quest, null, null, false)", nativeQuery = true)
    int insertOpen(@Param("userId") Long userId, @Param("quest") String quest);

    @Transactional
    @Modifying
    @Query(value = "insert ignore into starter_quest_progress (user_id, quest, done_at, claimed_at, backfilled) "
            + "values (:userId, :quest, :now, null, false)", nativeQuery = true)
    int insertDone(@Param("userId") Long userId, @Param("quest") String quest, @Param("now") Instant now);

    @Transactional
    @Modifying
    @Query(value = "insert ignore into starter_quest_progress (user_id, quest, done_at, claimed_at, backfilled) "
            + "values (:userId, :quest, :now, :now, true)", nativeQuery = true)
    int insertBackfilled(@Param("userId") Long userId, @Param("quest") String quest, @Param("now") Instant now);

    @Transactional
    @Modifying
    @Query("update StarterQuestProgress p set p.doneAt = :now where p.user.id = :userId and p.quest = :quest and p.doneAt is null")
    int markDone(@Param("userId") Long userId, @Param("quest") String quest, @Param("now") Instant now);

    @Transactional
    @Modifying
    @Query("update StarterQuestProgress p set p.claimedAt = :now where p.user.id = :userId and p.quest = :quest "
            + "and p.doneAt is not null and p.claimedAt is null")
    int claim(@Param("userId") Long userId, @Param("quest") String quest, @Param("now") Instant now);
}
