package com.tamagochi.tamagochi.service.auth;

import com.tamagochi.tamagochi.domain.auth.DeviceAccount;
import com.tamagochi.tamagochi.domain.auth.StoreUsers;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.exception.UnauthorizedException;
import com.tamagochi.tamagochi.repository.auth.DeviceAccountRepository;
import com.tamagochi.tamagochi.service.user.UserProfileService;
import com.tamagochi.tamagochi.service.user.UserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DeviceAuthServiceTest {

    private static final String DEVICE = "3f1b2c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d";
    private static final String SECRET = "s".repeat(40);

    private final DeviceAccountRepository devices = mock(DeviceAccountRepository.class);
    private final UserService userService = mock(UserService.class);
    private final UserProfileService profiles = mock(UserProfileService.class);
    private final AuthTokenService tokens = mock(AuthTokenService.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-17T12:00:00Z"), ZoneId.of("Asia/Seoul"));

    private DeviceAuthService service(boolean enabled, int maxNew) {
        when(tokens.issue(anyString())).thenAnswer(i -> "token-of-" + i.getArgument(0));
        when(tokens.getTtlSeconds()).thenReturn(43200L);
        User user = mock(User.class);
        when(userService.createUser(anyString(), anyString())).thenReturn(user);
        when(profiles.ensureProfile(user)).thenReturn(user);
        return new DeviceAuthService(devices, userService, profiles, tokens, clock, enabled, maxNew);
    }

    @Test
    @DisplayName("처음 보는 기기: 손님 사용자(store_…)를 만들어 묶고 토큰을 준다. 비밀값은 해시로만 남는다")
    void firstLogin() {
        DeviceAuthService service = service(true, 300);
        when(devices.findByDeviceId(DEVICE)).thenReturn(Optional.empty());

        var r = service.login(DEVICE, SECRET);

        assertThat(r.fresh()).isTrue();
        assertThat(r.tossUserId()).startsWith(StoreUsers.PREFIX).hasSize(StoreUsers.PREFIX.length() + 32);
        assertThat(r.token()).isEqualTo("token-of-" + r.tossUserId());
        assertThat(StoreUsers.is(r.tossUserId())).isTrue();
        ArgumentCaptor<DeviceAccount> saved = ArgumentCaptor.forClass(DeviceAccount.class);
        verify(devices).save(saved.capture());
        assertThat(saved.getValue().getDeviceId()).isEqualTo(DEVICE);
        assertThat(saved.getValue().getUserKey()).isEqualTo(r.tossUserId());
        assertThat(saved.getValue().getSecretHash()).isEqualTo(DeviceAuthService.sha256(SECRET)).doesNotContain(SECRET);
        verify(userService).createUser(r.tossUserId(), r.tossUserId());
    }

    @Test
    @DisplayName("아는 기기: 비밀값이 맞으면 같은 사용자로 토큰을 주고, 틀리면 401. 새 사용자를 만들지 않는다")
    void knownDevice() {
        DeviceAuthService service = service(true, 300);
        when(devices.findByDeviceId(DEVICE)).thenReturn(Optional.of(new DeviceAccount(DEVICE, DeviceAuthService.sha256(SECRET), "store_abc", Instant.now(clock))));

        var r = service.login(DEVICE, SECRET);
        assertThat(r.fresh()).isFalse();
        assertThat(r.tossUserId()).isEqualTo("store_abc");

        assertThatThrownBy(() -> service.login(DEVICE, "x".repeat(40))).isInstanceOf(UnauthorizedException.class);
        verify(userService, never()).createUser(anyString(), anyString());
        verify(devices, never()).save(any());
    }

    @Test
    @DisplayName("닫혀 있으면 아무도 못 들어오고, 꼴이 틀린 번호 · 짧은 비밀값은 401, 하루 새 계정 수를 넘으면 STORE_BUSY")
    void rejects() {
        assertThatThrownBy(() -> service(false, 300).login(DEVICE, SECRET)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "STORE_CLOSED");

        DeviceAuthService open = service(true, 2);
        assertThatThrownBy(() -> open.login("짧다", SECRET)).isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> open.login(DEVICE, "short")).isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> open.login(null, null)).isInstanceOf(UnauthorizedException.class);

        when(devices.findByDeviceId(DEVICE)).thenReturn(Optional.empty());
        when(devices.countByCreatedAtAfter(any())).thenReturn(2L);
        assertThatThrownBy(() -> open.login(DEVICE, SECRET)).isInstanceOf(CodedException.class).hasFieldOrPropertyWithValue("code", "STORE_BUSY");
        verify(devices, never()).save(any());
    }
}
