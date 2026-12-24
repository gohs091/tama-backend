package com.tamagochi.tamagochi.repository.tamagotchi;

import com.tamagochi.tamagochi.domain.tamagotchi.PetStatus;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TamagotchiRepository extends JpaRepository<Tamagotchi, Long> {

    Optional<Tamagotchi> findFirstByUserIdAndStatusOrderByIdDesc(Long userId, PetStatus status);

    default Optional<Tamagotchi> findActiveByUserId(Long userId) {
        return findFirstByUserIdAndStatusOrderByIdDesc(userId, PetStatus.ACTIVE);
    }

    List<Tamagotchi> findAllByStatus(PetStatus status);

    Optional<Tamagotchi> findByPublicId(String publicId);

    List<Tamagotchi> findAllByOwnDoodleIdAndStatus(String ownDoodleId, PetStatus status);

    boolean existsByOwnDoodleId(String ownDoodleId);

    List<Tamagotchi> findAllByUserId(Long userId);

    List<Tamagotchi> findTop500ByPublicIdIsNull();

    List<Tamagotchi> findTop500ByEvolutionStageAndEggSinceIsNullAndIdGreaterThanOrderByIdAsc(com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage stage, Long after);

    @org.springframework.data.jpa.repository.Query("select t.id from Tamagotchi t where t.id > :after and " +
            "(t.babyImageBase64 is not null or t.childImageBase64 is not null or t.adultImageBase64 is not null) order by t.id")
    List<Long> findIdsWithBase64Images(@org.springframework.data.repository.query.Param("after") long after,
                                       org.springframework.data.domain.Pageable page);
}
