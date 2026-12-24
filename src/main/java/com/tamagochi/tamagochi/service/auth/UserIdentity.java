package com.tamagochi.tamagochi.service.auth;

import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.ForbiddenException;
import com.tamagochi.tamagochi.exception.UnauthorizedException;
import com.tamagochi.tamagochi.repository.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

@Component
@RequiredArgsConstructor
public class UserIdentity {

    public static final String AUTH_USER_ATTRIBUTE = "authUserId";

    private final UserRepository userRepository;
    private final AuthSettings authSettings;

    public void requireSame(String claimedTossUserId) {
        if (!authSettings.isEnabled()) return;
        Object authed = RequestContextHolder.currentRequestAttributes()
                .getAttribute(AUTH_USER_ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
        if (authed == null || !authed.equals(claimedTossUserId)) {
            throw new ForbiddenException("본인의 데이터만 사용할 수 있어요.");
        }
    }

    public User resolve(String claimedTossUserId) {
        requireSame(claimedTossUserId);
        return find(claimedTossUserId);
    }

    public User current() {
        Object authed = RequestContextHolder.currentRequestAttributes()
                .getAttribute(AUTH_USER_ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
        if (authed == null) throw new UnauthorizedException("로그인이 필요해요.");
        return find(authed.toString());
    }

    private User find(String tossUserId) {
        return userRepository.findByTossUserId(tossUserId)
                .orElseThrow(() -> new IllegalStateException("유저가 존재하지 않습니다."));
    }
}
