package com.tamagochi.tamagochi.domain.friend;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/**
 * 친구에게 덤으로 먹인 고기 · 알약 (준 사람 → 받은 사람, 하루에 한 줄).
 * 내 끄적이에게 먹일 때 놀러 온 친구의 끄적이도 같이 먹는다 (2026-12-17 주인: "값은 그대로 두고 친구는 덤으로 먹이자").
 * 하루에 줄 수 있는 수를 세고, 받은 사람이 다음에 들어와 "○○님이 고기를 줬어요"를 볼 때 쓴다 (seen: 받은 사람이 봤다).
 */
@Entity
@Table(name = "friend_treat", uniqueConstraints = @UniqueConstraint(columnNames = {"giver_id", "receiver_id", "treat_day"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FriendTreat {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "giver_id", nullable = false)
    private Long giverId;

    @Column(name = "receiver_id", nullable = false)
    private Long receiverId;

    @Column(name = "treat_day", nullable = false)   // day 는 H2 의 예약어다
    private LocalDate day;

    @Column(nullable = false)
    private int meats;

    @Column(nullable = false)
    private int pills;

    @Column(nullable = false)
    private boolean seen;

    public FriendTreat(Long giverId, Long receiverId, LocalDate day) {
        this.giverId = giverId;
        this.receiverId = receiverId;
        this.day = day;
    }

    public int total() {
        return meats + pills;
    }

    /** 하나 더 줬다: 받은 사람이 다시 보게 한다 */
    public void add(boolean meat) {
        if (meat) this.meats++;
        else this.pills++;
        this.seen = false;
    }

    public void markSeen() {
        this.seen = true;
    }
}
