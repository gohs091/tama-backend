package com.tamagochi.tamagochi.repository.tamagotchi;

import com.tamagochi.tamagochi.domain.tamagotchi.PetGrowDay;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface PetGrowDayRepository extends JpaRepository<PetGrowDay, Long> {

    Optional<PetGrowDay> findByPetPublicIdAndGrowDate(String petPublicId, LocalDate growDate);

    List<PetGrowDay> findByPetPublicIdOrderByGrowDateAsc(String petPublicId);
}
