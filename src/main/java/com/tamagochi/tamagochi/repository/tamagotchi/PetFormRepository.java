package com.tamagochi.tamagochi.repository.tamagotchi;

import com.tamagochi.tamagochi.domain.tamagotchi.PetForm;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PetFormRepository extends JpaRepository<PetForm, Long> {

    boolean existsByPetPublicIdAndStage(String petPublicId, String stage);

    List<PetForm> findByPetPublicIdOrderByIdAsc(String petPublicId);
}
