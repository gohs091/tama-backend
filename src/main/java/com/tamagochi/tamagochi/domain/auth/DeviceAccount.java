package com.tamagochi.tamagochi.domain.auth;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "device_account", uniqueConstraints = @UniqueConstraint(columnNames = "device_id"),
        indexes = @Index(name = "idx_device_account_created", columnList = "created_at"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DeviceAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "device_id", nullable = false, length = 64)
    private String deviceId;

    @Column(name = "secret_hash", nullable = false, length = 64)
    private String secretHash;

    @Column(name = "user_key", nullable = false, length = 64)
    private String userKey;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public DeviceAccount(String deviceId, String secretHash, String userKey, Instant now) {
        this.deviceId = deviceId;
        this.secretHash = secretHash;
        this.userKey = userKey;
        this.createdAt = now;
    }
}
