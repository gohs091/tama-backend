package com.tamagochi.tamagochi.domain.friend;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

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

    @Column(name = "treat_day", nullable = false)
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

    public void add(boolean meat) {
        if (meat) this.meats++;
        else this.pills++;
        this.seen = false;
    }

    public void markSeen() {
        this.seen = true;
    }
}
