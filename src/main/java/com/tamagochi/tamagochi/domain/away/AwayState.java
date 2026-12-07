package com.tamagochi.tamagochi.domain.away;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 하루 이야기 (한 사람에 한 줄): 내가 없는 동안 끄적이가 광장에서 겨루고 온 그날의 이야기와, 봤는지.
 * 날이 바뀌어 처음 물어볼 때 그날의 이야기를 만들어 덮어쓴다 (지난 이야기는 남기지 않는다).
 * 끄적이가 바뀌면 그날은 이야기가 없다: 새 끄적이의 이야기는 다음 날부터 생긴다 (깨어나자마자 "놀다 왔어"라고 하지 않게).
 */
@Entity
@Table(name = "away_state", uniqueConstraints = @UniqueConstraint(name = "uk_away_state_user", columnNames = "user_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AwayState {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** 이 이야기의 끄적이 (Tamagotchi.publicId). 비어 있으면 아직 시작하지 않았다 */
    @Column(name = "pet_public_id", length = 32)
    private String petPublicId;

    /** 이야기의 날 (한국 날짜). 오늘이 아니면 오늘의 이야기를 새로 만든다 */
    @Column(name = "story_day")
    private LocalDate day;

    /** 그날의 이야기 (AwayViews.Stored 의 JSON: 만난 아이들 · 주워 온 응원카드). 없으면 그날은 이야기가 없다 */
    @Column(name = "story_json", columnDefinition = "TEXT")
    private String storyJson;

    /** 봤다 (주워 온 카드가 있었으면 받았다) */
    @Column(name = "seen", nullable = false)
    private boolean seen;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public static AwayState blank(Long userId, LocalDateTime now) {
        AwayState s = new AwayState();
        s.userId = userId;
        s.seen = true;
        s.createdAt = now;
        s.updatedAt = now;
        return s;
    }

    /** 새 끄적이로 시작한다: 오늘은 이야기가 없다 */
    public void start(String petPublicId, LocalDate today, LocalDateTime now) {
        this.petPublicId = petPublicId;
        this.day = today;
        this.storyJson = null;
        this.seen = true;
        this.updatedAt = now;
    }

    /** 그날의 이야기를 적는다 (아직 안 본 것이 된다) */
    public void fill(LocalDate day, String storyJson, LocalDateTime now) {
        this.day = day;
        this.storyJson = storyJson;
        this.seen = false;
        this.updatedAt = now;
    }

    public void markSeen(LocalDateTime now) {
        this.seen = true;
        this.updatedAt = now;
    }
}
