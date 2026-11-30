package com.tamagochi.tamagochi.repository.duel;

import com.tamagochi.tamagochi.domain.duel.DuelBag;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface DuelBagRepository extends JpaRepository<DuelBag, Long> {

    Optional<DuelBag> findByPetPublicId(String petPublicId);
}
