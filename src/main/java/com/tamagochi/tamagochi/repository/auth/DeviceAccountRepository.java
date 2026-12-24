package com.tamagochi.tamagochi.repository.auth;

import com.tamagochi.tamagochi.domain.auth.DeviceAccount;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;

public interface DeviceAccountRepository extends JpaRepository<DeviceAccount, Long> {

    Optional<DeviceAccount> findByDeviceId(String deviceId);

    long countByCreatedAtAfter(Instant since);
}
