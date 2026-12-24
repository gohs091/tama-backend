package com.tamagochi.tamagochi.domain.inklook;

import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Entity
@Table(name = "ink_look", uniqueConstraints = {
        @UniqueConstraint(name = "uk_ink_look_public", columnNames = "public_id"),
        @UniqueConstraint(name = "uk_ink_look_what", columnNames = {"user_id", "owner_key", "stage", "ink_id"})
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@org.hibernate.annotations.DynamicUpdate
public class InkLook {
    public static final String PAINTING = "PAINTING";
    public static final String READY = "READY";
    public static final String FAILED = "FAILED";

    public static final List<String> STAGES = List.of("child", "adult");
    public static final List<String> SLOTS = List.of("side", "back", "thumb");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "public_id", nullable = false, length = 32)
    private String publicId;

    @Column(name = "owner_key", nullable = false, length = 40)
    private String ownerKey;

    @Column(name = "stage", nullable = false, length = 8)
    private String stage;

    @Column(name = "ink_id", nullable = false, length = 60)
    private String inkId;

    @Column(name = "status", nullable = false, length = 10)
    private String status;

    @Column(name = "paid_red_ink", nullable = false)
    private int paidRedInk;

    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "fail_reason", length = 200)
    private String failReason;

    @Column(name = "origin_ref", nullable = false, length = 200)
    private String originRef;

    @Column(name = "base_ref", nullable = false, length = 200)
    private String baseRef;

    @Column(name = "kind", length = 40)
    private String kind;

    @Column(name = "faction", length = 20)
    private String faction;

    @Column(name = "side_key", length = 200)
    private String sideKey;

    @Column(name = "back_key", length = 200)
    private String backKey;

    @Column(name = "thumb_key", length = 200)
    private String thumbKey;

    @Column(name = "facing", length = 8)
    private String facing;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "ready_at")
    private LocalDateTime readyAt;

    public static InkLook bought(Long userId, String ownerKey, String stage, String inkId, String originRef, String baseRef,
                                 String kind, String faction, int paidRedInk, LocalDateTime now) {
        if (!STAGES.contains(stage)) throw new IllegalArgumentException("잉크를 바를 수 없는 단계예요: " + stage);
        InkLook l = new InkLook();
        l.userId = userId;
        l.publicId = Tamagotchi.newPublicId();
        l.ownerKey = ownerKey;
        l.stage = stage;
        l.inkId = inkId;
        l.originRef = originRef;
        l.baseRef = baseRef;
        l.kind = kind == null || kind.isBlank() ? null : kind.length() > 40 ? kind.substring(0, 40) : kind;
        l.faction = faction == null || faction.isBlank() || faction.length() > 20 ? null : faction;
        l.status = PAINTING;
        l.paidRedInk = paidRedInk;
        l.attempts = 1;
        l.createdAt = now;
        return l;
    }

    public boolean isReady() {
        return READY.equals(status);
    }

    public void keep(String slot, String key) {
        switch (slot) {
            case "side" -> sideKey = key;
            case "back" -> backKey = key;
            case "thumb" -> thumbKey = key;
            default -> throw new IllegalArgumentException("모르는 그림 자리예요: " + slot);
        }
    }

    public String key(String slot) {
        return switch (slot) {
            case "side" -> sideKey;
            case "back" -> backKey;
            case "thumb" -> thumbKey;
            default -> throw new IllegalArgumentException("모르는 그림 자리예요: " + slot);
        };
    }

    public void keepFacing(String facing) {
        this.facing = facing;
    }

    public List<String> missing() {
        return SLOTS.stream().filter(s -> key(s) == null).toList();
    }

    public void ready(LocalDateTime now) {
        if (!missing().isEmpty()) throw new IllegalStateException("아직 없는 그림이 있어요: " + missing());
        this.status = READY;
        this.failReason = null;
        this.readyAt = now;
    }

    public void failed(String reason) {
        if (isReady()) return;
        this.status = FAILED;
        this.failReason = reason == null ? "알 수 없는 까닭" : reason.length() > 200 ? reason.substring(0, 200) : reason;
    }

    public void retry() {
        if (!FAILED.equals(status)) throw new IllegalStateException("다시 그릴 것이 없어요.");
        this.status = PAINTING;
        this.attempts++;
    }
}
