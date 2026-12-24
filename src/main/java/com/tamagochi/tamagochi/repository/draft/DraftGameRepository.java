package com.tamagochi.tamagochi.repository.draft;

import com.tamagochi.tamagochi.domain.draft.DraftGame;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface DraftGameRepository extends JpaRepository<DraftGame, Long> {

    long countByRunId(Long runId);

    @Query("select g.runId from DraftGame g where g.id = :id and g.userId = :userId")
    Optional<Long> runIdOf(@Param("id") Long id, @Param("userId") Long userId);
}
