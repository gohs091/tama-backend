package com.tamagochi.tamagochi.domain.owndoodle;

import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 값을 내고 그린 "나만의 끄적이" 한 마리의 그림 묶음 (2026-12-06 주인: 처음에 한 번 값을 내면 일반 진화 그림을 다 받아 두고, 그린 끄적이는 다시 쓸 수 있어야 한다).
 * 스타팅 끄적이(StarterCatalog)가 앱에 든 그림 묶음이라면, 이것은 그 사람만의 그림 묶음이다:
 * 밑그림 한 장에서 세 단계(낙서 · 스케치 · 완성작)의 옆모습 · 뒷모습 · 큰 그림을 그려 S3 에 두고, 키만 여기에 적는다.
 * 2026-12-12 부터는 한꺼번에 그리지 않는다: 깨어날 때 낙서 옆모습 한 장, 스케치 · 완성작이 될 때 그 단계의 세 장 (paintUpTo · grow).
 * 알이 이 묶음을 데려가면(Tamagotchi.adoptOwnDoodle) 진화할 때 그릴 것이 없다. 잡혀가거나 다른 끄적이를 키운 뒤에도 다시 데려올 수 있다.
 */
@Entity
@Table(name = "own_doodle", uniqueConstraints = {
        @UniqueConstraint(name = "uk_own_doodle_public", columnNames = "public_id"),
        @UniqueConstraint(name = "uk_own_doodle_request", columnNames = {"user_id", "request_id"})
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@org.hibernate.annotations.DynamicUpdate   // 그림 여러 장이 같이 올라온다: 바뀐 칸만 고쳐서 서로의 칸을 덮어쓰지 않는다
public class OwnDoodle {

    /** 값을 받았고 그리는 중 */
    public static final String PAINTING = "PAINTING";
    /** 지금까지 그릴 것(needed)을 다 그렸다: 데려갈 수 있다 */
    public static final String READY = "READY";
    /** 그리다 실패했다: 값을 다시 받지 않고 다시 그릴 수 있다 */
    public static final String FAILED = "FAILED";

    /** 단계 (그림 자리의 앞머리) */
    public static final List<String> STAGES = List.of("baby", "child", "adult");
    /** 그림 자리: 단계의 옆모습 · 뒷모습(-back) · 큰 그림(-thumb) */
    public static final List<String> SLOTS = List.of("baby", "child", "adult", "baby-back", "child-back", "adult-back", "baby-thumb", "child-thumb", "adult-thumb");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** 그림 폴더의 이름이자 앱이 부르는 id (S3: public/pets/{publicId}/…) */
    @Column(name = "public_id", nullable = false, length = 32)
    private String publicId;

    /** 사는 요청의 id (앱이 만든다): 같은 요청이 두 번 와도 한 번만 값을 받는다 */
    @Column(name = "request_id", nullable = false, length = 40)
    private String requestId;

    @Column(name = "status", nullable = false, length = 10)
    private String status;

    /** 무엇을 그렸나 (그림을 보고 알아본 이름. 모르면 null) */
    @Column(name = "kind", length = 40)
    private String kind;

    /** 진영 (낙서 · 스케치의 색에 쓰인다. 없으면 null) */
    @Column(name = "faction", length = 20)
    private String faction;

    /** 낸 붉은 잉크 */
    @Column(name = "paid_red_ink", nullable = false)
    private int paidRedInk;

    /** 그리기를 시도한 횟수 */
    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "fail_reason", length = 200)
    private String failReason;

    /** 밑그림 (S3 키). 저장소가 꺼져 있으면(로컬 · 테스트) sketchData 에 둔다 */
    @Column(name = "sketch_key", length = 200)
    private String sketchKey;

    @Lob
    @Column(name = "sketch_data", columnDefinition = "LONGTEXT")
    private String sketchData;

    /** 어디서 왔나: null 그린 밑그림 / "photo" 고른 사진 */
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

    /** 옆모습이 바라보는 쪽 (left · right. 모르면 null) */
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

    /**
     * 어느 단계까지 그리나 (2026-12-12 주인: 내 그림이 일찍 살아나야 한다. 그림 값은 진화의 검은 잉크가 낸다).
     * 0: 낙서 옆모습만 · 1: 스케치 옆모습 · 뒷모습 · 큰 그림까지 · 2: 완성작까지. 키운 끄적이가 자랄 때 올린다 (grow).
     * null 은 예전 끄적이: 아홉 장을 한꺼번에 그린다 (예전 그대로)
     */
    @Column(name = "paint_up_to")
    private Integer paintUpTo;

    public static OwnDoodle bought(Long userId, String requestId, String faction, int paidRedInk, LocalDateTime now) {
        return bought(userId, requestId, faction, null, paidRedInk, now);
    }

    /** kind: 그린 사람이 확인 · 고친 이름 (없으면 그릴 때 그림을 보고 정한다) */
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
        d.paintUpTo = 0;   // 처음에는 낙서 옆모습 한 장만 그린다
        return d;
    }

    /**
     * 사진으로 만든 끄적이: 사진은 저장소(공개 주소)에 올리지 않고 여기(sketch_data)에만 둔다. 낙서를 그리고 나면 지운다 (forgetPhoto).
     * 그 뒤의 단계는 앞 단계의 그림을 보고 그린다 (2026-12-14)
     */
    public void keepPhoto(String data) {
        this.sketchKey = null;
        this.sketchData = data;
        this.source = "photo";
    }

    /** 낙서를 다 그렸다: 원본 사진을 지운다 */
    public void forgetPhoto() {
        if (isPhoto()) this.sketchData = null;
    }

    public boolean isPhoto() {
        return "photo".equals(source);
    }

    /** 밑그림을 둔다: S3 키, 또는(저장소가 꺼져 있으면) 그림 자체 */
    public void keepSketch(String key, String data) {
        this.sketchKey = key;
        this.sketchData = key == null ? data : null;
    }

    public boolean isReady() {
        return READY.equals(status);
    }

    /** 알에 데려올 수 있다: 낙서 옆모습이 있다 (뒤 단계는 자랄 때 그린다. 그리는 중 · 멈춘 것이어도 된다) */
    public boolean hatchable() {
        return babyKey != null;
    }

    /** 그림 한 장을 받아 둔다 (slot: SLOTS 가운데 하나). 그리다 만 것도 남겨서, 다시 그릴 때 이어 그린다 */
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

    /**
     * 지금까지 있어야 하는 그림 자리. 낙서는 옆모습만 (뒷모습 · 큰 그림은 앱이 옆모습으로 대신한다),
     * 스케치 · 완성작은 그 단계가 되면 옆모습 · 뒷모습 · 큰 그림. 예전 끄적이(paintUpTo 가 null)는 아홉 장 다
     */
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

    /** 아직 없는 그림 자리 (그릴 것) */
    public List<String> missing() {
        return needed().stream().filter(s -> key(s) == null).toList();
    }

    /**
     * 키우는 끄적이가 stage 단계(0 낙서 · 1 스케치 · 2 완성작)가 됐다: 그 단계까지 그리게 한다. 내리지는 않는다. 예전 끄적이(null)는 그대로.
     * 다 그려 둔(READY) 것에 새로 그릴 것이 생기면 다시 그리는 중(PAINTING)으로 돌리고 true (부른 쪽이 그리기를 시작한다).
     * 그리는 중이면 그리는 쪽이 끝낼 때 남은 것을 이어 그리고(OwnDoodleService.finished), 멈춘(FAILED) 것은 다시 그리기로 이어 그린다
     */
    public boolean grow(int stage) {
        if (paintUpTo == null || stage <= paintUpTo) return false;
        this.paintUpTo = Math.min(stage, STAGES.size() - 1);
        if (!isReady() || missing().isEmpty()) return false;
        this.status = PAINTING;
        return true;
    }

    /** 다 그렸다. 지금까지 그릴 것이 하나라도 빠졌으면 다 그린 것이 아니다 */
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
