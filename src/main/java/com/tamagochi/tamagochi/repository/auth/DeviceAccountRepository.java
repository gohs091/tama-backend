package com.tamagochi.tamagochi.repository.auth;

import com.tamagochi.tamagochi.domain.auth.DeviceAccount;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;

public interface DeviceAccountRepository extends JpaRepository<DeviceAccount, Long> {

    Optional<DeviceAccount> findByDeviceId(String deviceId);

    /** 그때 뒤로 새로 생긴 기기 계정 수 (하루에 만들 수 있는 수를 볼 때) */
    long countByCreatedAtAfter(Instant since);
}
