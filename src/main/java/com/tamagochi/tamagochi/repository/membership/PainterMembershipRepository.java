package com.tamagochi.tamagochi.repository.membership;

import com.tamagochi.tamagochi.domain.membership.PainterMembership;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface PainterMembershipRepository extends JpaRepository<PainterMembership, Long> {

    Optional<PainterMembership> findByOrderId(String orderId);

    List<PainterMembership> findByUserIdOrderByCreatedAtDesc(Long userId);

    /** since 뒤에 시작한 회원 주문. 새것부터 200건 (환불 처리 화면의 최근 주문) */
    List<PainterMembership> findTop200ByCreatedAtGreaterThanEqualOrderByCreatedAtDesc(LocalDateTime since);
}
