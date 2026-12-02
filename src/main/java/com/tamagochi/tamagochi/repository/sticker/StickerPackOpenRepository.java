package com.tamagochi.tamagochi.repository.sticker;

import com.tamagochi.tamagochi.domain.sticker.PackPay;
import com.tamagochi.tamagochi.domain.sticker.StickerPackOpen;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface StickerPackOpenRepository extends JpaRepository<StickerPackOpen, Long> {

    /** 한 요청으로 뜯은 봉지들 (멱등: 있으면 다시 뜯지 않고 이것을 돌려준다) */
    List<StickerPackOpen> findByUserIdAndRequestIdOrderBySeqAsc(Long userId, String requestId);

    /** 하루 상한: 이 사람이 이것으로 since 부터 뜯은 봉지 수 (광장 덤이면 떨어진 스티커 수) */
    long countByUserIdAndPayAndCreatedAtGreaterThanEqual(Long userId, PackPay pay, Instant since);

    /** 기간 안의 줄 수 (퀘스트 CARD: 사냥에서 주운 계책) */
    long countByUserIdAndPayAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(Long userId, PackPay pay, Instant from, Instant to);

    /** 잉크 하루 상한: 이 사람이 이 봉지를 이것으로 since 부터 뜯은 봉지 수 */
    long countByUserIdAndPackIdAndPayAndCreatedAtGreaterThanEqual(Long userId, String packId, PackPay pay, Instant since);

    List<StickerPackOpen> findByUserIdOrderByIdAsc(Long userId);
}
