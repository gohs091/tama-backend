package com.tamagochi.tamagochi.service.sticker;

import com.tamagochi.tamagochi.domain.spar.SparRoster;
import com.tamagochi.tamagochi.domain.sticker.PackPay;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.sticker.StickerAccountRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.plaza.HuntService;
import com.tamagochi.tamagochi.service.plaza.PlazaService.HuntResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;

/**
 * 광장 덤의 하루 상한(스티커 3장)이 동시 사냥에서도 넘지 않고, 덤이 막혀도 사냥은 된다.
 * 운영 MySQL 처럼 REPEATABLE READ 로 띄운다 (트랜잭션은 첫 읽기 때 본 것을 끝까지 본다).
 */
@TestPropertySource(properties = "spring.datasource.hikari.transaction-isolation=TRANSACTION_REPEATABLE_READ")
class StickerHuntCapTest extends StickerTestSupport {

    @MockitoSpyBean StickerAccountRepository spiedAccounts;
    @MockitoSpyBean StickerPackDropService drops;

    @Autowired HuntService huntService;
    @Autowired TamagotchiRepository tamagotchiRepository;
    @Autowired PlatformTransactionManager txManager;

    private final String enemy = SparRoster.all().get(0).id();

    private long huntStickers(long userId) {
        return openRepository.findByUserIdOrderByIdAsc(userId).stream().filter(o -> o.getPay() == PackPay.HUNT).count();
    }

    private StickerViews.HuntView huntView(User u) {
        return stickerService.shop(u).hunt();
    }

    @Test
    @DisplayName("여덟 스레드가 한꺼번에 80번 스티커 덤을 넣으려 해도 그날 3장만 들어간다 (잠겨 있으면 건너뜀)")
    void concurrentDropsStopAtCap() throws Exception {
        User u = newUser(0, 0);
        long id = u.getId();
        stickerService.ensureAccount(id);
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger given = new AtomicInteger();
        AtomicInteger skipped = new AtomicInteger();
        List<Future<?>> done = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            done.add(pool.submit(() -> {
                start.await();
                for (int i = 0; i < 10; i++) {
                    try {
                        if (stickerService.huntDrop(id, "boar", false, true, Math.random(), null) != null) given.incrementAndGet();
                    } catch (RuntimeException e) {   // 잠겨 있음(NOWAIT): 이번 마리 몫은 건너뜀
                        skipped.incrementAndGet();
                    }
                }
                return null;
            }));
        }
        start.countDown();
        for (Future<?> f : done) f.get(60, TimeUnit.SECONDS);
        pool.shutdown();

        assertThat(given.get()).isEqualTo(3);
        assertThat(huntStickers(id)).isEqualTo(3);
        assertThat(huntView(u).sticker().today()).isEqualTo(3);
        assertThat(stickerService.huntDrop(id, "boar", false, true, 0.5, null)).isNull();
    }

    @Test
    @DisplayName("상한 직전(2장)에 미리 본 뒤, 잠그기 전에 다른 사냥이 3장째를 넣고 커밋해도 4장째는 들어가지 않는다")
    void recountAfterLockSeesRivalCommit() {
        User u = newUser(0, 0);
        long id = u.getId();
        assertThat(stickerService.huntDrop(id, "boar", false, true, 0.1, null)).isNotNull();
        assertThat(stickerService.huntDrop(id, "boar", false, true, 0.2, null)).isNotNull();

        // 첫 잠금 직전에 한 번만: 다른 사냥(새 트랜잭션)이 3장째를 넣고 커밋한다
        AtomicReference<Runnable> beforeLock = new AtomicReference<>(
                () -> assertThat(stickerService.huntDrop(id, "rival", false, true, 0.3, null)).isNotNull());
        // 저장소는 JDK 프록시라 callRealMethod 를 못 쓴다: 진짜 빈에 넘기는 기본 답(스파이가 쓰는 것)에 맡긴다
        Answer<?> real = Mockito.mockingDetails(spiedAccounts).getMockCreationSettings().getDefaultAnswer();
        doAnswer(inv -> {
            Runnable r = beforeLock.getAndSet(null);
            if (r != null) r.run();
            return real.answer(inv);
        }).when(spiedAccounts).tryLockByUserId(anyLong());

        assertThat(stickerService.huntDrop(id, "boar", false, true, 0.4, null)).isNull();
        assertThat(beforeLock.get()).isNull();
        assertThat(huntStickers(id)).isEqualTo(3);
    }

    @Test
    @DisplayName("지갑 줄이 잠겨 있으면(같은 사람이 봉지 일 중) 덤만 건너뛰고 사냥은 기다리지 않고 그대로 받는다")
    void lockedAccountSkipsDropNotHunt() throws Exception {
        User u = newUser(0, 0);
        tamagotchiRepository.save(Tamagotchi.builder().user(u).name("끄적이").evolutionStage(EvolutionStage.BABY)
                .hunger(40).strength(60).poopCount(0).sleeping(false).build());
        stickerService.ensureAccount(u.getId());
        doAnswer(inv -> drops.roll(inv.getArgument(0), inv.getArgument(1), 0.0, 0.0, 0.5)).when(drops).roll(anyLong(), any());

        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        TransactionTemplate tx = new TransactionTemplate(txManager);
        ExecutorService holder = Executors.newSingleThreadExecutor();
        Future<?> held = holder.submit(() -> tx.executeWithoutResult(st -> {
            spiedAccounts.lockByUserId(u.getId()).orElseThrow();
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
            assertThat(r.ink()).isEqualTo(1);
            assertThat(r.sticker()).isNull();
            assertThat(ink(u)).isEqualTo(1);
        } finally {
            release.countDown();
            held.get(30, TimeUnit.SECONDS);
            holder.shutdown();
        }
        assertThat(huntStickers(u.getId())).isZero();

        HuntResult after = huntService.hunt(u.getId(), enemy, false);   // 풀리면 다시 들어간다
        assertThat(after.sticker()).isNotNull();
        assertThat(after.sticker().sticker()).isNotNull();
    }
}
