package com.tamagochi.tamagochi.service.user;

import com.tamagochi.tamagochi.domain.point.PointWallet;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.point.PointWalletRepository;
import com.tamagochi.tamagochi.repository.user.UserRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class UserService {

    private final UserRepository userRepository;
    private final PointWalletRepository pointWalletRepository;

    public static final int WELCOME_INK = 500;

    @Transactional
    public User createUser(String tossUserId, String nickname) {
        return userRepository.findByTossUserId(tossUserId)
                .orElseGet(() -> {
                    User user = User.builder()
                            .tossUserId(tossUserId)
                            .nickname(nickname)
                            .build();
                    userRepository.save(user);

                    PointWallet wallet = PointWallet.builder()
                            .user(user)
                            .balance(WELCOME_INK)
                            .build();
                    pointWalletRepository.save(wallet);

                    log.info("신규 유저 생성 - tossUserId: {}", tossUserId);
                    return user;
                });
    }
}