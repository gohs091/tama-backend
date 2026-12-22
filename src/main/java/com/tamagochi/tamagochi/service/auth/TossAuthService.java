package com.tamagochi.tamagochi.service.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.tamagochi.tamagochi.exception.UnauthorizedException;
import com.tamagochi.tamagochi.service.toss.TossPartnerApiClient;
import com.tamagochi.tamagochi.service.user.UserProfileService;
import com.tamagochi.tamagochi.service.user.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class TossAuthService {

    private static final String EXCHANGE_PATH = "/api-partner/v1/apps-in-toss/users/anon-key/exchange";

    private final TossPartnerApiClient tossClient;
    private final UserService userService;
    private final UserProfileService userProfileService;
    private final AuthTokenService tokenService;
    private final AuthSettings authSettings;

    public record LoginResult(String tossUserId, String token, long expiresInSeconds) {
    }

    public LoginResult login(String code) {
        if (!authSettings.isEnabled()) {
            throw new IllegalStateException("로그인이 꺼져 있어요.");
        }
        if (code == null || code.isBlank()) {
            throw new UnauthorizedException("로그인 코드가 없어요.");
        }
        String anonKey = extractAnonKey(tossClient.post(EXCHANGE_PATH, Map.of("code", code)));
        String tossUserId = userIdFromAnonKey(anonKey);
        var user = userProfileService.ensureProfile(userService.createUser(tossUserId, tossUserId));
        log.info("로그인 - user={}, code={}", user.getId(), user.getUserCode());
        return new LoginResult(tossUserId, tokenService.issue(tossUserId), tokenService.getTtlSeconds());
    }

    static String userIdFromAnonKey(String anonKey) {
        return "toss_" + anonKey;
    }

    static String extractAnonKey(JsonNode root) {
        if (!"SUCCESS".equals(root.path("resultType").asText())) {
            throw new UnauthorizedException("로그인에 실패했어요.");
        }
        String anonKey = root.path("success").path("anonKey").asText("");
        if (anonKey.isBlank()) {
            throw new UnauthorizedException("로그인에 실패했어요.");
        }
        return anonKey;
    }
}
