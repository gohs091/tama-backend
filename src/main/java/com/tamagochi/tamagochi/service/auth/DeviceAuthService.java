package com.tamagochi.tamagochi.service.auth;

import com.tamagochi.tamagochi.domain.auth.DeviceAccount;
import com.tamagochi.tamagochi.domain.auth.StoreUsers;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.exception.UnauthorizedException;
import com.tamagochi.tamagochi.repository.auth.DeviceAccountRepository;
import com.tamagochi.tamagochi.service.user.UserProfileService;
import com.tamagochi.tamagochi.service.user.UserService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
@Slf4j
public class DeviceAuthService {

    private static final Pattern DEVICE_ID = Pattern.compile("[A-Za-z0-9-]{20,64}");
    private static final int SECRET_MIN = 32, SECRET_MAX = 128;

    private final DeviceAccountRepository devices;
    private final UserService userService;
    private final UserProfileService userProfileService;
    private final AuthTokenService tokenService;
    private final Clock clock;
    private final boolean enabled;
    private final int maxNewPerDay;

    public DeviceAuthService(DeviceAccountRepository devices, UserService userService, UserProfileService userProfileService,
                             AuthTokenService tokenService, Clock clock,
                             @Value("${tamagotchi.store.enabled:false}") boolean enabled,
                             @Value("${tamagotchi.store.max-new-per-day:300}") int maxNewPerDay) {
        this.devices = devices;
        this.userService = userService;
        this.userProfileService = userProfileService;
        this.tokenService = tokenService;
        this.clock = clock;
        this.enabled = enabled;
        this.maxNewPerDay = maxNewPerDay;
    }

    public record LoginResult(String tossUserId, String token, long expiresInSeconds, boolean fresh) {}

    @Transactional
    public LoginResult login(String deviceId, String secret) {
        if (!enabled) throw new CodedException("STORE_CLOSED", "아직 열리지 않았어요.");
        if (deviceId == null || !DEVICE_ID.matcher(deviceId).matches() || secret == null || secret.length() < SECRET_MIN || secret.length() > SECRET_MAX) {
            throw new UnauthorizedException("로그인에 실패했어요.");
        }
        String hash = sha256(secret);
        DeviceAccount known = devices.findByDeviceId(deviceId).orElse(null);
        if (known != null) {
            if (!MessageDigest.isEqual(known.getSecretHash().getBytes(StandardCharsets.UTF_8), hash.getBytes(StandardCharsets.UTF_8))) {
                throw new UnauthorizedException("로그인에 실패했어요.");
            }
            return new LoginResult(known.getUserKey(), tokenService.issue(known.getUserKey()), tokenService.getTtlSeconds(), false);
        }
        Instant now = Instant.now(clock);
        if (devices.countByCreatedAtAfter(now.minus(Duration.ofDays(1))) >= maxNewPerDay) {
            log.warn("스토어 로그인: 하루에 만들 수 있는 새 계정 수를 넘었다 ({})", maxNewPerDay);
            throw new CodedException("STORE_BUSY", "지금은 새로 시작할 수 없어요. 잠시 뒤에 다시 해 주세요.");
        }
        String userKey = StoreUsers.PREFIX + UUID.randomUUID().toString().replace("-", "");
        var user = userProfileService.ensureProfile(userService.createUser(userKey, userKey));
        devices.save(new DeviceAccount(deviceId, hash, userKey, now));
        log.info("스토어 로그인: 새 기기 계정 - user={}, code={}", user.getId(), user.getUserCode());
        return new LoginResult(userKey, tokenService.issue(userKey), tokenService.getTtlSeconds(), true);
    }

    static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
