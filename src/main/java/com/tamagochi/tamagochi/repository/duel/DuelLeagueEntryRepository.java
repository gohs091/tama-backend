package com.tamagochi.tamagochi.repository.duel;

import com.tamagochi.tamagochi.domain.duel.DuelLeagueEntry;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DuelLeagueEntryRepository extends JpaRepository<DuelLeagueEntry, Long> {

    List<DuelLeagueEntry> findByLeagueIdOrderByIdAsc(Long leagueId);

    long countByLeagueId(Long leagueId);

    Optional<DuelLeagueEntry> findByLeagueIdAndUserId(Long leagueId, Long userId);

    /** 내 신청 (새것부터) */
    List<DuelLeagueEntry> findByUserIdOrderByIdDesc(Long userId, Pageable page);
}
