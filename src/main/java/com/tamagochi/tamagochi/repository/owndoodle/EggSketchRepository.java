package com.tamagochi.tamagochi.repository.owndoodle;

import com.tamagochi.tamagochi.domain.owndoodle.EggSketch;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

public interface EggSketchRepository extends JpaRepository<EggSketch, Long> {

    Optional<EggSketch> findByUserId(Long userId);

    @Transactional
    long deleteByUserId(Long userId);
}
