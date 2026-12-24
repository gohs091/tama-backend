package com.tamagochi.tamagochi.repository.usage;

import com.tamagochi.tamagochi.domain.usage.UsageEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface UsageEventRepository extends JpaRepository<UsageEvent, Long> {

    List<UsageEvent> findByUserIdOrderByIdAsc(Long userId);

    @Modifying
    @Query("delete from UsageEvent e where e.userId = :userId")
    int deleteAllOfUser(@Param("userId") Long userId);
}
