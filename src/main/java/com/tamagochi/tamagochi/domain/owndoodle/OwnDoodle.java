package com.tamagochi.tamagochi.domain.owndoodle;

import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "own_doodle", uniqueConstraints = {
        @UniqueConstraint(name = "uk_own_doodle_public", columnNames = "public_id"),
        @UniqueConstraint(name = "uk_own_doodle_request", columnNames = {"user_id", "request_id"})
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@org.hibernate.annotations.DynamicUpdate
public class OwnDoodle {
    public static final String PAINTING = "PAINTING";
    public static final String READY = "READY";
    public static final String FAILED = "FAILED";

    public static final List<String> STAGES = List.of("baby", "child", "adult");
    public static final List<String> SLOTS = List.of("baby", "child", "adult", "baby-back", "child-back", "adult-back", "baby-thumb", "child-thumb", "adult-thumb");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "public_id", nullable = false, length = 32)
    private String publicId;

    @Column(name = "request_id", nullable = false, length = 40)
    private String requestId;

    @Column(name = "status", nullable = false, length = 10)
    private String status;

    @Column(name = "kind", length = 40)
    private String kind;

    @Column(name = "faction", length = 20)
    private String faction;

    @Column(name = "paid_red_ink", nullable = false)
    private int paidRedInk;

    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "fail_reason", length = 200)
    private String failReason;

    @Column(name = "sketch_key", length = 200)
    private String sketchKey;

    @Lob
    @Column(name = "sketch_data", columnDefinition = "LONGTEXT")
    private String sketchData;

    @Column(name = "source", length = 10)
    private String source;

    @Column(name = "baby_key", length = 200)
    private String babyKey;
    @Column(name = "child_key", length = 200)
    private String childKey;
    @Column(name = "adult_key", length = 200)
    private String adultKey;
    @Column(name = "baby_back_key", length = 200)
    private String babyBackKey;
    @Column(name = "child_back_key", length = 200)
    private String childBackKey;
    @Column(name = "adult_back_key", length = 200)
    private String adultBackKey;
    @Column(name = "baby_thumb_key", length = 200)
    private String babyThumbKey;
    @Column(name = "child_thumb_key", length = 200)
    private String childThumbKey;
    @Column(name = "adult_thumb_key", length = 200)
    private String adultThumbKey;

    @Column(name = "baby_facing", length = 8)
    private String babyFacing;
    @Column(name = "child_facing", length = 8)
    private String childFacing;
    @Column(name = "adult_facing", length = 8)
    private String adultFacing;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "ready_at")
    private LocalDateTime readyAt;

    @Column(name = "paint_up_to")
    private Integer paintUpTo;

    public static OwnDoodle bought(Long userId, String requestId, String faction, int paidRedInk, LocalDateTime now) {
        return bought(userId, requestId, faction, null, paidRedInk, now);
    }

    public static OwnDoodle bought(Long userId, String requestId, String faction, String kind, int paidRedInk, LocalDateTime now) {
        OwnDoodle d = new OwnDoodle();
        d.keepKind(kind == null ? null : kind.trim());
        d.userId = userId;
        d.faction = faction == null || faction.isBlank() || faction.length() > 20 ? null : faction;
        d.publicId = Tamagotchi.newPublicId();
        d.requestId = requestId;
        d.status = PAINTING;
        d.paidRedInk = paidRedInk;
        d.attempts = 1;
        d.createdAt = now;
        d.paintUpTo = 0;
        return d;
    }

    public void keepPhoto(String data) {
        this.sketchKey = null;
        this.sketchData = data;
        this.source = "photo";
    }

    public void forgetPhoto() {
        if (isPhoto()) this.sketchData = null;
    }

    public boolean isPhoto() {
        return "photo".equals(source);
    }

    public void keepSketch(String key, String data) {
        this.sketchKey = key;
        this.sketchData = key == null ? data : null;
    }

    public boolean isReady() {
        return READY.equals(status);
    }

    public boolean hatchable() {
        return babyKey != null;
    }

    public void keep(String slot, String key) {
        switch (slot) {
            case "baby" -> babyKey = key;
            case "child" -> childKey = key;
            case "adult" -> adultKey = key;
            case "baby-back" -> babyBackKey = key;
            case "child-back" -> childBackKey = key;
            case "adult-back" -> adultBackKey = key;
            case "baby-thumb" -> babyThumbKey = key;
            case "child-thumb" -> childThumbKey = key;
            case "adult-thumb" -> adultThumbKey = key;
            default -> throw new IllegalArgumentException("모르는 그림 자리예요: " + slot);
        }
    }

    public String key(String slot) {
        return switch (slot) {
            case "baby" -> babyKey;
            case "child" -> childKey;
            case "adult" -> adultKey;
            case "baby-back" -> babyBackKey;
            case "child-back" -> childBackKey;
            case "adult-back" -> adultBackKey;
            case "baby-thumb" -> babyThumbKey;
            case "child-thumb" -> childThumbKey;
            case "adult-thumb" -> adultThumbKey;
            default -> throw new IllegalArgumentException("모르는 그림 자리예요: " + slot);
        };
    }

    public void keepFacing(String stage, String facing) {
        switch (stage) {
            case "baby" -> babyFacing = facing;
            case "child" -> childFacing = facing;
            case "adult" -> adultFacing = facing;
            default -> throw new IllegalArgumentException("모르는 단계예요: " + stage);
        }
    }

    public String facing(String stage) {
        return switch (stage) {
            case "baby" -> babyFacing;
            case "child" -> childFacing;
            case "adult" -> adultFacing;
            default -> throw new IllegalArgumentException("모르는 단계예요: " + stage);
        };
    }

    public void keepKind(String kind) {
        if (kind != null && !kind.isBlank()) this.kind = kind.length() > 40 ? kind.substring(0, 40) : kind;
    }

    public List<String> needed() {
        if (paintUpTo == null) return SLOTS;
        List<String> out = new ArrayList<>(List.of("baby"));
        for (int i = 1; i <= Math.min(paintUpTo, STAGES.size() - 1); i++) {
            String stage = STAGES.get(i);
            out.add(stage);
            out.add(stage + "-back");
            out.add(stage + "-thumb");
        }
        return out;
    }

    public List<String> missing() {
        return needed().stream().filter(s -> key(s) == null).toList();
    }

    public boolean grow(int stage) {
        if (paintUpTo == null || stage <= paintUpTo) return false;
        this.paintUpTo = Math.min(stage, STAGES.size() - 1);
        if (!isReady() || missing().isEmpty()) return false;
        this.status = PAINTING;
        return true;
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
