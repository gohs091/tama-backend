package com.tamagochi.tamagochi.service.sticker;

import com.tamagochi.tamagochi.domain.spar.SparRoster;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.sticker.StickerPackCardRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.plaza.HuntService;
import com.tamagochi.tamagochi.service.plaza.PlazaService.HuntResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

/**
 * 광장 사냥 + 스티커 덤 (켠 앱): 덤이 실패해도 사냥의 경험치 · 잉크 · 포만감은 그대로이고, 덤 쪽은 통째로 되돌려진다.
 * 사냥 쪽 난수는 늘 "쿠폰과 스티커 둘 다 걸림"으로 바꿔 둔다 (StickerPackDropService 를 감싼다. 5판부터 쿠폰 확률은 0 이라 스티커만 걸린다).
 */
class StickerHuntFailureTest extends StickerTestSupport {

    /** 장마다 한 줄 적기가 실패한다 (스티커 덤의 마지막 쓰기) */
    @MockitoBean StickerPackCardRepository brokenCards;
    @MockitoSpyBean StickerPackDropService drops;

    @Autowired HuntService huntService;
    @Autowired TamagotchiRepository tamagotchiRepository;
    @Autowired PlatformTransactionManager txManager;

    private final String enemy = SparRoster.all().get(0).id();

    private User hunter() {
        User u = newUser(0, 0);
        tamagotchiRepository.save(Tamagotchi.builder().user(u).name("끄적이").evolutionStage(EvolutionStage.BABY)
                .hunger(40).strength(60).poopCount(0).sleeping(false).build());
        return u;
    }

    private void alwaysDrop() {
        doAnswer(inv -> drops.roll(inv.getArgument(0), inv.getArgument(1), 0.0, 0.0, 0.5)).when(drops).roll(anyLong(), any());
    }

    @Test
    @DisplayName("스티커 덤이 실패해도 사냥은 그대로 받고(경험치 · 잉크 · 포만감), 덤의 쿠폰 · 기록은 하나도 남지 않는다")
    void stickerFailureDoesNotTouchHunt() {
        when(brokenCards.save(any())).thenThrow(new IllegalStateException("디스크가 가득 참"));
        alwaysDrop();
        User u = hunter();
        int satietyBefore = 100 - tamagotchiRepository.findActiveByUserId(u.getId()).orElseThrow().getHunger();

        HuntResult r = huntService.hunt(u.getId(), enemy, false);

        assertThat(r.ok()).isTrue();
        assertThat(r.exp()).isPositive();
        assertThat(r.ink()).isEqualTo(5);
        assertThat(r.sticker()).isNull();
        assertThat(pouch(u)).isEqualTo(5);
        Tamagotchi after = tamagotchiRepository.findActiveByUserId(u.getId()).orElseThrow();
        assertThat(100 - after.getHunger()).isEqualTo(satietyBefore - 1);
        assertThat(coupons(u)).isZero();   // 스티커에서 실패: 덤 트랜잭션이 통째로 되돌려진다
        assertThat(grantRepository.findByUserIdOrderByIdAsc(u.getId())).isEmpty();
        assertThat(openRepository.findByUserIdOrderByIdAsc(u.getId())).isEmpty();
        assertThat(stockRepository.findByUserId(u.getId())).isEmpty();
        reset(brokenCards);
    }

    @Test
    @DisplayName("덤이 잘 되면 HuntResult 에 쿠폰과 스티커가 실리고, 사냥 몫도 그대로다")
    void dropRidesOnHuntResult() {
        alwaysDrop();
        User u = hunter();
        HuntResult r = huntService.hunt(u.getId(), enemy, false);
        assertThat(r.ok()).isTrue();
        assertThat(r.ink()).isEqualTo(5);
        assertThat(r.sticker()).isNotNull();
        assertThat(r.sticker().coupon()).isNull();   // 5판: 쿠폰은 떨어지지 않는다
        assertThat(r.sticker().sticker()).isNotNull();
        assertThat(coupons(u)).isZero();
        assertThat(pouch(u)).isEqualTo(5);

        assertThat(huntService.hunt(u.getId(), enemy, false).sticker()).isNotNull();
        assertThat(huntService.hunt(u.getId(), enemy, false).sticker()).isNotNull();
        HuntResult fourth = huntService.hunt(u.getId(), enemy, false);   // 오늘 상한 3장: 덤 없음, 사냥은 그대로
        assertThat(fourth.ok()).isTrue();
        assertThat(fourth.sticker()).isNull();
        assertThat(fourth.ink()).isEqualTo(5);
        assertThat(pouch(u)).isEqualTo(20);
    }

    @Test
    @DisplayName("지갑 줄이 잠겨 있으면(같은 사람이 봉지 일 중) 덤만 건너뛰고 사냥은 기다리지 않고 그대로 받는다. 풀리면 다시 들어간다")
    void lockedAccountSkipsDropNotHunt() throws Exception {
        alwaysDrop();
        User u = hunter();
        stickerService.ensureAccount(u.getId());

        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        TransactionTemplate tx = new TransactionTemplate(txManager);
        ExecutorService holder = Executors.newSingleThreadExecutor();
        Future<?> held = holder.submit(() -> tx.executeWithoutResult(st -> {
            accountRepository.lockByUserId(u.getId()).orElseThrow();
            locked.countDown();
            try {
                release.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));
        try {
            assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
            HuntResult r = huntService.hunt(u.getId(), enemy, false);
            assertThat(r.ok()).isTrue();
            assertThat(r.ink()).isEqualTo(5);
            assertThat(r.sticker()).isNull();
            assertThat(pouch(u)).isEqualTo(5);
        } finally {
            release.countDown();
            held.get(30, TimeUnit.SECONDS);
            holder.shutdown();
        }
        assertThat(openRepository.findByUserIdOrderByIdAsc(u.getId())).isEmpty();

        HuntResult after = huntService.hunt(u.getId(), enemy, false);
        assertThat(after.sticker()).isNotNull();
        assertThat(after.sticker().sticker()).isNotNull();
    }
}
