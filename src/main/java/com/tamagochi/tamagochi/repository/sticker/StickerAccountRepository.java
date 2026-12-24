package com.tamagochi.tamagochi.repository.sticker;

import com.tamagochi.tamagochi.domain.sticker.StickerAccount;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface StickerAccountRepository extends JpaRepository<StickerAccount, Long> {

    Optional<StickerAccount> findByUserId(Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from StickerAccount a where a.userId = :userId")
    Optional<StickerAccount> lockByUserId(@Param("userId") Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "0"))
    @Query("select a from StickerAccount a where a.userId = :userId")
    Optional<StickerAccount> tryLockByUserId(@Param("userId") Long userId);
}
