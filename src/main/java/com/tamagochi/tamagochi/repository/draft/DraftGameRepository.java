package com.tamagochi.tamagochi.repository.draft;

import com.tamagochi.tamagochi.domain.draft.DraftGame;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DraftGameRepository extends JpaRepository<DraftGame, Long> {

    List<DraftGame> findByRunIdOrderByGameNoAsc(Long runId);

    long countByRunId(Long runId);

    /** 판 줄을 읽지 않고 그 판의 런만 (런을 먼저 잠근 뒤 판을 읽으려고) */
    @Query("select g.runId from DraftGame g where g.id = :id and g.userId = :userId")
    Optional<Long> runIdOf(@Param("id") Long id, @Param("userId") Long userId);
}
