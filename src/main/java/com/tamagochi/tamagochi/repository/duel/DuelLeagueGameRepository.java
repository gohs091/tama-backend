package com.tamagochi.tamagochi.repository.duel;

import com.tamagochi.tamagochi.domain.duel.DuelLeagueGame;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DuelLeagueGameRepository extends JpaRepository<DuelLeagueGame, Long> {

    List<DuelLeagueGame> findByLeagueIdOrderByIdAsc(Long leagueId);
}
