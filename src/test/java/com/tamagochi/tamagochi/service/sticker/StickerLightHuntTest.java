package com.tamagochi.tamagochi.service.sticker;

import com.tamagochi.tamagochi.domain.spar.SparRoster;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.economy.DailyPlayService;
import com.tamagochi.tamagochi.service.plaza.HuntService;
import com.tamagochi.tamagochi.service.plaza.PlazaService.HuntResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;

/**
 * 가벼운 사냥(PR #101: 하루 칸을 사냥과 같은 트랜잭션에서 센다)과 스티커 덤이 함께 켜진 사냥.
 * 하루 칸 → 끄적이 → 지갑을 잡은 사냥 트랜잭션 안에서 스티커 덤이 따로(새 트랜잭션, NOWAIT) 돌아도
 * 사냥 몫 · 하루 칸 · 덤이 모두 들어간다.
 */
@TestPropertySource(properties = {"economy.hunt.light-kills-per-day=1000", "economy.hunt.pouch-per-kill=3"})
class StickerLightHuntTest extends StickerTestSupport {

    @MockitoSpyBean StickerPackDropService drops;
    @Autowired HuntService huntService;
    @Autowired TamagotchiRepository tamagotchiRepository;
    @Autowired DailyPlayService dailyPlayService;

    @Test
    @DisplayName("가벼운 사냥 + 스티커 덤: 주머니 잉크는 설정 값, 하루 칸은 마리마다 +1, 덤은 하루 상한대로 한 번")
    void lightHuntWithStickerDrop() {
        doAnswer(inv -> drops.roll(inv.getArgument(0), inv.getArgument(1), 0.0, 0.0, 0.5)).when(drops).roll(anyLong(), any());
        User u = newUser(0, 0);
        tamagotchiRepository.save(Tamagotchi.builder().user(u).name("끄적이").evolutionStage(EvolutionStage.BABY)
                .hunger(40).strength(60).poopCount(0).sleeping(false).build());
        String enemy = SparRoster.all().get(0).id();

        HuntResult first = huntService.hunt(u.getId(), enemy, false);
        HuntResult second = huntService.hunt(u.getId(), enemy, false);
        HuntResult third = huntService.hunt(u.getId(), enemy, false);
        HuntResult fourth = huntService.hunt(u.getId(), enemy, false);

        assertThat(first.ok()).isTrue();
        assertThat(first.ink()).isEqualTo(3);
        assertThat(first.sticker()).isNotNull();
        assertThat(first.sticker().coupon()).isNull();   // 쿠폰은 떨어지지 않는다
        assertThat(first.sticker().sticker()).isNotNull();
        assertThat(second.sticker().sticker()).isNotNull();
        assertThat(third.sticker().sticker()).isNotNull();
        assertThat(fourth.sticker()).isNull();   // 오늘 스티커 3장은 다 받음
        assertThat(fourth.ink()).isEqualTo(3);
        assertThat(pouch(u)).isEqualTo(12);
        assertThat(ink(u)).isZero();
        assertThat(dailyPlayService.today(u.getId()).hunts()).isEqualTo(4);
        assertThat(coupons(u)).isZero();
    }
}
