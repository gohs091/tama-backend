package com.tamagochi.tamagochi.repository.tower;

import com.tamagochi.tamagochi.domain.tower.TowerProgress;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface TowerProgressRepository extends JpaRepository<TowerProgress, Long> {
    Optional<TowerProgress> findByUserId(Long userId);

    @Query("select p.id from TowerProgress p where p.onExpedition = true")
    List<Long> findIdsOnExpedition();
}
