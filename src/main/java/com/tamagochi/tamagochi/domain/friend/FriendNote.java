package com.tamagochi.tamagochi.domain.friend;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 친구에게 남긴 한마디 (보낸 사람 → 받는 사람). 대화 기록이 아니라 "지금 남아 있는 한마디" 하나다: 다시 남기면 덮어쓴다.
 * 받는 사람의 홈에 놀러 온 내 끄적이가 이 말을 말풍선으로 하고 있다 (2026-12-17 주인: "메신저처럼 뭐해? 이렇게 물어볼 수 있는 거지").
 * seen: 받는 사람이 말풍선을 눌러 봤다 (다시 남기면 새 말이라 false 로 돌아간다)
 */
@Entity
@Table(name = "friend_note", uniqueConstraints = @UniqueConstraint(columnNames = {"from_user_id", "to_user_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FriendNote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "from_user_id", nullable = false)
    private Long fromUserId;

    @Column(name = "to_user_id", nullable = false)
    private Long toUserId;

    /** 다듬은 말 (ChatRules.clean: 30자까지) */
    @Column(name = "note_text", nullable = false, length = 80)
    private String text;

    @Column(name = "written_at", nullable = false)
    private Instant writtenAt;

    @Column(nullable = false)
    private boolean seen;

    public FriendNote(Long fromUserId, Long toUserId, String text, Instant now) {
        this.fromUserId = fromUserId;
        this.toUserId = toUserId;
        write(text, now);
    }

    public void write(String text, Instant now) {
        this.text = text;
        this.writtenAt = now;
        this.seen = false;
    }

    public void markSeen() {
        this.seen = true;
    }
}
