package com.tamagochi.tamagochi.repository.promotion;

import com.tamagochi.tamagochi.domain.promotion.PromotionGrant;
import com.tamagochi.tamagochi.domain.promotion.PromotionGrantStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface PromotionGrantRepository extends JpaRepository<PromotionGrant, Long> {
    @Query("select count(g) from PromotionGrant g where g.user.id = :userId and g.grantDate = :grantDate "
            + "and g.status <> :status and (g.kind is null or g.kind <> 'EVOLUTION')")
    long countByUserIdAndGrantDateAndStatusNot(@Param("userId") Long userId, @Param("grantDate") LocalDate grantDate,
                                              @Param("status") PromotionGrantStatus status);

    long countByTrainingSessionIdStartingWith(String keyPrefix);

    long countByTrainingSessionIdStartingWithAndStatusNot(String keyPrefix, PromotionGrantStatus status);

    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("update PromotionGrant g set g.status = :to, g.updatedAt = :now where g.id = :id and g.status = :from")
    int claim(@Param("id") Long id, @Param("from") PromotionGrantStatus from,
              @Param("to") PromotionGrantStatus to, @Param("now") LocalDateTime now);

    @EntityGraph(attributePaths = "user")
    Optional<PromotionGrant> findWithUserById(Long id);

    @EntityGraph(attributePaths = "user")
    List<PromotionGrant> findTop50ByStatusAndUpdatedAtBeforeOrderByIdAsc(PromotionGrantStatus status, LocalDateTime before);
}
