package com.tamagochi.tamagochi.service.user;

import com.tamagochi.tamagochi.domain.user.NicknameHistory;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.user.NicknameHistoryRepository;
import com.tamagochi.tamagochi.repository.user.UserRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class UserProfileService {

    private static final int CODE_RETRIES = 10;

    private final UserRepository userRepository;
    private final NicknameHistoryRepository historyRepository;

    @Transactional
    public User ensureProfile(User user) {
        if (user.getUserCode() == null) {
            user.assignUserCode(newUniqueCode());
            log.info("유저 코드 부여 - user={}, code={}", user.getId(), user.getUserCode());
        }
        if (NicknameRules.needsNickname(user.getNickname(), user.getTossUserId())) {
            setNickname(user, NicknameRules.randomNickname());
        }
        return userRepository.save(user);
    }

    @Transactional
    public User changeNickname(User user, String raw) {
        String nickname = NicknameRules.clean(raw);
        if (!nickname.equals(user.getNickname())) {
            setNickname(user, nickname);
            log.info("닉네임 변경 - user={}, code={}", user.getId(), user.getUserCode());
        }
        return userRepository.save(user);
    }

    private void setNickname(User user, String nickname) {
        user.changeNickname(nickname);
        historyRepository.save(new NicknameHistory(user.getId(), nickname));
    }

    private String newUniqueCode() {
        for (int i = 0; i < CODE_RETRIES; i++) {
            String code = NicknameRules.randomUserCode();
            if (!userRepository.existsByUserCode(code)) return code;
        }
        throw new IllegalStateException("유저 코드를 만들지 못했어요.");
    }
}
