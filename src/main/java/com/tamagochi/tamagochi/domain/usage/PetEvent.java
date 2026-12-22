package com.tamagochi.tamagochi.domain.usage;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "pet_event", indexes = {
        @Index(name = "idx_pet_event_user", columnList = "user_id, created_at"),
        @Index(name = "idx_pet_event_pet", columnList = "pet_public_id"),
        @Index(name = "idx_pet_event_type", columnList = "type, created_at"),
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PetEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "pet_public_id", length = 32)
    private String petPublicId;

    @Column(name = "type", nullable = false, length = 16)
    private String type;

    @Column(name = "stage", length = 10)
    private String stage;

    @Column(name = "cause", length = 32)
    private String cause;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public PetEvent(Long userId, String petPublicId, PetEventType type, String stage, String cause, LocalDateTime createdAt) {
        this.userId = userId;
        this.petPublicId = petPublicId;
        this.type = type.name();
        this.stage = stage;
        this.cause = cause;
        this.createdAt = createdAt;
    }
}
