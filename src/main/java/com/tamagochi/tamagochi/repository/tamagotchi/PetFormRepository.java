package com.tamagochi.tamagochi.repository.tamagotchi;

import com.tamagochi.tamagochi.domain.tamagotchi.PetForm;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface PetFormRepository extends JpaRepository<PetForm, Long> {

    boolean existsByPetPublicIdAndStage(String petPublicId, String stage);

    List<PetForm> findByPetPublicIdOrderByIdAsc(String petPublicId);

    @Query("select distinct f.petPublicId from PetForm f where f.userId = :userId and f.petPublicId is not null")
    List<String> findPetPublicIdsByUserId(@Param("userId") Long userId);
}
