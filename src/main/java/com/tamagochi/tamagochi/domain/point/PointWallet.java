package com.tamagochi.tamagochi.domain.point;

import com.tamagochi.tamagochi.domain.user.User;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "point_wallet")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Builder
@AllArgsConstructor
public class PointWallet {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false)
    private int balance;

    @Column(name = "red_ink")
    private Integer redInk;

    public int redInkBalance() {
        return redInk == null ? 0 : redInk;
    }

    public void chargeRedInk(int amount) {
        this.redInk = redInkBalance() + amount;
    }

    public void useRedInk(int amount) {
        if (redInkBalance() < amount) {
            throw new IllegalStateException("붉은 잉크가 부족합니다.");
        }
        this.redInk = redInkBalance() - amount;
    }

    @Version
    private Long version;

    @Column(name = "bath_date")
    private java.time.LocalDate bathDate;
    @Column(name = "bath_started_at")
    private java.time.Instant bathStartedAt;
    @Column(name = "bath_settled")
    private Boolean bathSettled;

    public boolean bathRunning() {
        return bathStartedAt != null && !Boolean.TRUE.equals(bathSettled);
    }

    public void startBath(java.time.LocalDate today, java.time.Instant now) {
        this.bathDate = today;
        this.bathStartedAt = now;
        this.bathSettled = false;
    }

    public void settleBath() {
        this.bathSettled = true;
    }

    @Column(name = "visit_reward_at")
    private java.time.Instant visitRewardAt;

    public void markVisitReward(java.time.Instant now) {
        this.visitRewardAt = now;
    }

    @Column(name = "hunt_pouch")
    private Integer huntPouch;

    public int pouchAmount() {
        return huntPouch == null ? 0 : huntPouch;
    }

    public int addToPouch(int amount, int cap) {
        int added = Math.max(0, Math.min(amount, cap - pouchAmount()));
        if (added > 0) this.huntPouch = pouchAmount() + added;
        return added;
    }

    public int emptyPouch() {
        int amount = pouchAmount();
        this.huntPouch = 0;
        return amount;
    }

    public void charge(int amount) {
        this.balance += amount;
    }

    public void use(int amount) {
        if (this.balance < amount) {
            throw new IllegalStateException("포인트가 부족합니다.");
        }
        this.balance -= amount;
    }
}
