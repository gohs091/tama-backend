package com.tamagochi.tamagochi.repository.duel;

import com.tamagochi.tamagochi.domain.duel.DuelMatch;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DuelMatchRepository extends JpaRepository<DuelMatch, Long> {

    List<DuelMatch> findByLeagueIdOrderByIdAsc(Long leagueId);
}
