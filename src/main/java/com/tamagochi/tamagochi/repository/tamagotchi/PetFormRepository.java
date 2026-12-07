package com.tamagochi.tamagochi.repository.tamagotchi;

import com.tamagochi.tamagochi.domain.tamagotchi.PetForm;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface PetFormRepository extends JpaRepository<PetForm, Long> {

    boolean existsByPetPublicIdAndStage(String petPublicId, String stage);

    List<PetForm> findByPetPublicIdOrderByIdAsc(String petPublicId);

    /** 이 유저가 키웠던 끄적이들의 공개 ID (새 알이 되면 ID 가 바뀌므로 예전 것은 여기에만 남는다). 탈퇴할 때 그림을 지우려고 쓴다 */
    @Query("select distinct f.petPublicId from PetForm f where f.userId = :userId and f.petPublicId is not null")
    List<String> findPetPublicIdsByUserId(@Param("userId") Long userId);
}
