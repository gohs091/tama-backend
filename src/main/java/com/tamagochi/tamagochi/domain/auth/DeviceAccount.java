package com.tamagochi.tamagochi.domain.auth;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 스토어판(토스 밖의 앱)의 기기 계정 (2026-12-17). 토스 로그인이 없는 앱은 처음 켤 때 기기 번호와 비밀값을 만들어 보내고,
 * 서버는 그 기기에 손님 사용자 하나를 묶는다. 토큰이 끝나면 같은 번호 · 비밀값으로 다시 들어온다.
 * 비밀값은 해시로만 둔다 (번호만 알아서는 남의 계정으로 들어올 수 없다).
 */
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

    /** 비밀값의 SHA-256 (16진 64자) */
    @Column(name = "secret_hash", nullable = false, length = 64)
    private String secretHash;

    /** 이 기기에 묶인 사용자의 id (users.toss_user_id 칸에 들어가는 값: store_ 로 시작한다) */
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
