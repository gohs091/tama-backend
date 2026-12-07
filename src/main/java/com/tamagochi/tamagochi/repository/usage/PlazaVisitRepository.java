package com.tamagochi.tamagochi.repository.usage;

import com.tamagochi.tamagochi.domain.usage.PlazaVisit;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface PlazaVisitRepository extends JpaRepository<PlazaVisit, Long> {

    List<PlazaVisit> findByUserIdOrderByIdAsc(Long userId);

    /** 요즘 광장에 다녀간 사람들 (가장 최근에 다녀간 순서, 나는 빼고): 하루 이야기가 만날 끄적이를 여기서 찾는다 */
    @Query("select v.userId from PlazaVisit v where v.enteredAt >= :since and v.userId <> :me group by v.userId order by max(v.enteredAt) desc")
    List<Long> recentVisitors(@Param("me") Long me, @Param("since") LocalDateTime since, Pageable page);

    /** 탈퇴: 광장에 다녀간 기록을 지운다 */
    long deleteByUserId(Long userId);
}
