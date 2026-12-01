package com.tamagochi.tamagochi.service.retouch;

import com.tamagochi.tamagochi.controller.retouch.RetouchController;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.auth.UserIdentity;
import com.tamagochi.tamagochi.service.storage.PetImageFetcher;
import com.tamagochi.tamagochi.service.storage.PetImageStore;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * 스위치(PET_RETOUCH_ENABLED → tamagotchi.retouch.enabled)가 꺼지면 보강하기 빈이 없다 → API 는 404.
 * 앱 전체를 따로 띄우지 않고(테스트 메모리) 두 빈의 조건만 본다. 꺼진 앱에서 세 주소가 모두 404(405 아님)인 것은 PR 에 적은 대로 한 번 확인했다.
 */
class RetouchOffTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(TamagotchiRepository.class, () -> mock(TamagotchiRepository.class))
            .withBean(PetImageStore.class, () -> mock(PetImageStore.class))
            .withBean(PetImageFetcher.class, () -> mock(PetImageFetcher.class))
            .withBean(UserIdentity.class, () -> mock(UserIdentity.class))
            .withBean(Clock.class, Clock::systemUTC)
            .withUserConfiguration(RetouchService.class, RetouchController.class);

    @Test
    @DisplayName("꺼지면 빈이 없다 (값이 없을 때도 없다: 기본값은 설정 파일이 켠다)")
    void off() {
        runner.withPropertyValues("tamagotchi.retouch.enabled=false").run(ctx -> {
            assertThat(ctx).doesNotHaveBean(RetouchService.class);
            assertThat(ctx).doesNotHaveBean(RetouchController.class);
        });
        runner.run(ctx -> assertThat(ctx).doesNotHaveBean(RetouchController.class));
    }

    @Test
    @DisplayName("켜면 두 빈이 생긴다")
    void on() {
        runner.withPropertyValues("tamagotchi.retouch.enabled=true").run(ctx -> {
            assertThat(ctx).hasSingleBean(RetouchService.class);
            assertThat(ctx).hasSingleBean(RetouchController.class);
        });
    }
}
