package com.tamagochi.tamagochi.domain.usage;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "usage_event", indexes = {
        @Index(name = "idx_usage_event_user", columnList = "user_id, received_at"),
        @Index(name = "idx_usage_event_name", columnList = "name, received_at"),
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UsageEvent {

    public static final int NAME_MAX = 64;
    public static final int PROPS_MAX = 1000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "name", nullable = false, length = NAME_MAX)
    private String name;

    @Column(name = "props", length = PROPS_MAX)
    private String props;

    @Column(name = "device_at", nullable = false)
    private long deviceAt;

    @Column(name = "received_at", nullable = false)
    private long receivedAt;

    public UsageEvent(Long userId, String name, String props, long deviceAt, long receivedAt) {
        this.userId = userId;
        this.name = name;
        this.props = props;
        this.deviceAt = deviceAt;
        this.receivedAt = receivedAt;
    }
}
