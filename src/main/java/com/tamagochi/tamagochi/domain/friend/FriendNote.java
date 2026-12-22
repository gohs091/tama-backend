package com.tamagochi.tamagochi.domain.friend;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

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
