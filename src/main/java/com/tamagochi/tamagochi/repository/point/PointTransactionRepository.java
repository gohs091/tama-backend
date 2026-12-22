package com.tamagochi.tamagochi.repository.point;

import com.tamagochi.tamagochi.domain.point.PointTransaction;
import com.tamagochi.tamagochi.domain.point.TransactionType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PointTransactionRepository extends JpaRepository<PointTransaction, Long> {
    Optional<PointTransaction> findByIdempotencyKey(String idempotencyKey);

    @Query("select t from PointTransaction t join fetch t.user where t.idempotencyKey = :key")
    Optional<PointTransaction> findWithUserByIdempotencyKey(@Param("key") String key);

    @Query("select t from PointTransaction t join fetch t.user where t.idempotencyKey in :keys")
    List<PointTransaction> findWithUserByIdempotencyKeyIn(@Param("keys") Collection<String> keys);

    @Query("select t from PointTransaction t join fetch t.user u where u.id = :userId and t.type = :type "
            + "and t.idempotencyKey like concat(:prefix, '%') order by t.createdAt desc, t.id desc")
    List<PointTransaction> findByUserAndKeyPrefix(@Param("userId") Long userId, @Param("type") TransactionType type,
                                                  @Param("prefix") String prefix, Pageable pageable);

    @Query("select t from PointTransaction t join fetch t.user where t.type = :type "
            + "and t.idempotencyKey like concat(:prefix, '%') and t.createdAt >= :since order by t.createdAt desc, t.id desc")
    List<PointTransaction> findByKeyPrefixSince(@Param("type") TransactionType type, @Param("prefix") String prefix,
                                                @Param("since") LocalDateTime since, Pageable pageable);

    @Query("select coalesce(sum(t.amount), 0) from PointTransaction t where t.user.id = :userId and t.type = :type "
            + "and t.currency = :currency and t.id > :afterId and t.idempotencyKey not like concat(:exceptPrefix, '%')")
    long sumAfterExcept(@Param("userId") Long userId, @Param("type") TransactionType type, @Param("currency") String currency,
                        @Param("afterId") Long afterId, @Param("exceptPrefix") String exceptPrefix);

    @Query("select coalesce(sum(t.amount), 0) from PointTransaction t where t.user.id = :userId and t.type = :type "
            + "and t.currency = :currency and t.id > :afterId and t.idempotencyKey like concat(:prefix, '%')")
    long sumAfterWithPrefix(@Param("userId") Long userId, @Param("type") TransactionType type, @Param("currency") String currency,
                            @Param("afterId") Long afterId, @Param("prefix") String prefix);

    @Query("select coalesce(sum(t.amount), 0) from PointTransaction t where t.user.id = :userId and t.type = :type "
            + "and t.currency is null and t.id > :afterId and t.idempotencyKey not like concat(:exceptPrefix, '%')")
    long sumBlackAfterExcept(@Param("userId") Long userId, @Param("type") TransactionType type,
                             @Param("afterId") Long afterId, @Param("exceptPrefix") String exceptPrefix);
}
