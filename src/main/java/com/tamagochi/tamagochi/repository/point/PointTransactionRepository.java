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

    // ---- 아래는 환불 처리 화면(관리자)용. 내역의 유저까지 한 번에 읽는다 ----

    @Query("select t from PointTransaction t join fetch t.user where t.idempotencyKey = :key")
    Optional<PointTransaction> findWithUserByIdempotencyKey(@Param("key") String key);

    @Query("select t from PointTransaction t join fetch t.user where t.idempotencyKey in :keys")
    List<PointTransaction> findWithUserByIdempotencyKeyIn(@Param("keys") Collection<String> keys);

    /** 한 유저의 내역 가운데 키가 prefix 로 시작하는 것 (예: "iap-" = 인앱결제 지급). 새것부터 */
    @Query("select t from PointTransaction t join fetch t.user u where u.id = :userId and t.type = :type "
            + "and t.idempotencyKey like concat(:prefix, '%') order by t.createdAt desc, t.id desc")
    List<PointTransaction> findByUserAndKeyPrefix(@Param("userId") Long userId, @Param("type") TransactionType type,
                                                  @Param("prefix") String prefix, Pageable pageable);

    /** since 뒤에 생긴 내역 가운데 키가 prefix 로 시작하는 것. 새것부터 */
    @Query("select t from PointTransaction t join fetch t.user where t.type = :type "
            + "and t.idempotencyKey like concat(:prefix, '%') and t.createdAt >= :since order by t.createdAt desc, t.id desc")
    List<PointTransaction> findByKeyPrefixSince(@Param("type") TransactionType type, @Param("prefix") String prefix,
                                                @Param("since") LocalDateTime since, Pageable pageable);

    /** afterId 내역보다 뒤에 남은 붉은 잉크(또는 currency 가 같은) 내역의 합. exceptPrefix 로 시작하는 키는 뺀다 */
    @Query("select coalesce(sum(t.amount), 0) from PointTransaction t where t.user.id = :userId and t.type = :type "
            + "and t.currency = :currency and t.id > :afterId and t.idempotencyKey not like concat(:exceptPrefix, '%')")
    long sumAfterExcept(@Param("userId") Long userId, @Param("type") TransactionType type, @Param("currency") String currency,
                        @Param("afterId") Long afterId, @Param("exceptPrefix") String exceptPrefix);

    /** afterId 내역보다 뒤에 남은, 키가 prefix 로 시작하는 내역의 합 (예: 그 뒤에 또 산 붉은 잉크) */
    @Query("select coalesce(sum(t.amount), 0) from PointTransaction t where t.user.id = :userId and t.type = :type "
            + "and t.currency = :currency and t.id > :afterId and t.idempotencyKey like concat(:prefix, '%')")
    long sumAfterWithPrefix(@Param("userId") Long userId, @Param("type") TransactionType type, @Param("currency") String currency,
                            @Param("afterId") Long afterId, @Param("prefix") String prefix);

    /** afterId 내역보다 뒤에 남은 검은 잉크(currency 가 비어 있는) 내역의 합. exceptPrefix 로 시작하는 키는 뺀다 */
    @Query("select coalesce(sum(t.amount), 0) from PointTransaction t where t.user.id = :userId and t.type = :type "
            + "and t.currency is null and t.id > :afterId and t.idempotencyKey not like concat(:exceptPrefix, '%')")
    long sumBlackAfterExcept(@Param("userId") Long userId, @Param("type") TransactionType type,
                             @Param("afterId") Long afterId, @Param("exceptPrefix") String exceptPrefix);
}
