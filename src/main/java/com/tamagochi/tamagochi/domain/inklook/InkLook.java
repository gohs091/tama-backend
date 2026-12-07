package com.tamagochi.tamagochi.domain.inklook;

import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 잉크를 발라 진화한 모습 한 벌 (2026-12-06 · 12-07 주인: 스타팅도 나만의 끄적이도 잉크를 바르면 다른 모습으로 자란다. 값은 따로 붉은 잉크 5개.
 * 한 번 그린 것은 저장해 두고, 같은 끄적이에 같은 잉크를 바르면 새로 그리지 않고 그대로 쓴다).
 * 한 벌 = 그 단계(스케치 · 완성작)의 옆모습 · 뒷모습 · 큰 그림. 그림은 S3 에 두고 키만 적는다.
 * 찾는 이름은 (사람, 끄적이, 단계, 잉크): 끄적이는 스타팅 id 또는 own:&lt;보관함 id&gt;. 사람마다 따로 둔다 (같은 토끼 · 같은 잉크라도 내 것은 내 것).
 */
@Entity
@Table(name = "ink_look", uniqueConstraints = {
        @UniqueConstraint(name = "uk_ink_look_public", columnNames = "public_id"),
        @UniqueConstraint(name = "uk_ink_look_what", columnNames = {"user_id", "owner_key", "stage", "ink_id"})
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@org.hibernate.annotations.DynamicUpdate   // 그림 여러 장이 같이 올라온다: 바뀐 칸만 고쳐서 서로의 칸을 덮어쓰지 않는다
public class InkLook {

    /** 값을 받았고 그리는 중 */
    public static final String PAINTING = "PAINTING";
    /** 세 장이 다 있다: 진화할 때 입을 수 있다 */
    public static final String READY = "READY";
    /** 그리다 실패했다: 값을 다시 받지 않고 다시 그릴 수 있다 */
    public static final String FAILED = "FAILED";

    /** 잉크를 발라 자랄 수 있는 단계 */
    public static final List<String> STAGES = List.of("child", "adult");
    /** 그림 자리: 옆모습 · 뒷모습 · 큰 그림 */
    public static final List<String> SLOTS = List.of("side", "back", "thumb");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** 그림 폴더의 이름이자 앱이 부르는 id (S3: public/pets/{publicId}/…) */
    @Column(name = "public_id", nullable = false, length = 32)
    private String publicId;

    /** 어느 끄적이의 모습인가: 스타팅 id, 또는 own:&lt;보관함 id&gt; */
    @Column(name = "owner_key", nullable = false, length = 40)
    private String ownerKey;

    /** child(스케치) · adult(완성작) */
    @Column(name = "stage", nullable = false, length = 8)
    private String stage;

    @Column(name = "ink_id", nullable = false, length = 60)
    private String inkId;

    @Column(name = "status", nullable = false, length = 10)
    private String status;

    /** 낸 값 (붉은 잉크) */
    @Column(name = "paid_red_ink", nullable = false)
    private int paidRedInk;

    /** 그려 본 횟수 (처음 것 포함) */
    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "fail_reason", length = 200)
    private String failReason;

    // 그릴 때 볼 것 (값을 낼 때 굳힌다: 그리다 멈춘 뒤 끄적이가 바뀌어도 같은 것을 보고 이어 그린다).
    // 저장소의 키, 또는 서버에 든 스타팅 그림이면 res:starters/<id>/<단계>.png

    /** 처음 그림: 나만의 끄적이는 밑그림, 스타팅은 낙서 그림 */
    @Column(name = "origin_ref", nullable = false, length = 200)
    private String originRef;

    /** 앞 단계의 옆모습 (이것이 자란 모습을 그린다) */
    @Column(name = "base_ref", nullable = false, length = 200)
    private String baseRef;

    /** 무엇인지 (토끼 · 강아지 …). 그림 분석이 이 말을 믿는다. 없으면 그림을 보고 정한다 */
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

    /** 옆모습이 바라보는 쪽 (left · right · front. 모르면 null) */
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

    /** 그림 한 장을 받아 둔다 (slot: SLOTS 가운데 하나). 그리다 만 것도 남겨서, 다시 그릴 때 이어 그린다 */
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

    /** 아직 없는 그림 자리 (그릴 것) */
    public List<String> missing() {
        return SLOTS.stream().filter(s -> key(s) == null).toList();
    }

    /** 다 그렸다. 그림이 하나라도 빠졌으면 다 그린 것이 아니다 */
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

    /** 실패한 것을 다시 그린다 (값은 다시 받지 않는다) */
    public void retry() {
        if (!FAILED.equals(status)) throw new IllegalStateException("다시 그릴 것이 없어요.");
        this.status = PAINTING;
        this.attempts++;
    }
}
