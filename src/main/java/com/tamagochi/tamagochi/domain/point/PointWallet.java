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

    // 붉은 잉크: 결제로만 얻는 재화라 검은 잉크와 따로 센다. 기존 지갑에는 비어 있다(null = 0개).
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

    // 잉크통 충전: 하루(KST) 한 번만 시작할 수 있고, 시작하면 최대 4시간까지 쌓인다. 기존 지갑에는 비어 있다(null).
    @Column(name = "bath_date")
    private java.time.LocalDate bathDate;      // 마지막으로 시작한 날짜
    @Column(name = "bath_started_at")
    private java.time.Instant bathStartedAt;   // 시작 시각
    @Column(name = "bath_settled")
    private Boolean bathSettled;               // 정산(잉크 지급)이 끝났는지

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

    // 접속 보상: 마지막으로 받은 시각. 4시간이 지나 다시 접속하면 또 받는다. 기존 지갑에는 비어 있다(null).
    @Column(name = "visit_reward_at")
    private java.time.Instant visitRewardAt;

    public void markVisitReward(java.time.Instant now) {
        this.visitRewardAt = now;
    }

    // 잉크 주머니: 광장 사냥의 검은 잉크가 지갑 대신 여기 쌓이고, 홈에서 정산하면 balance 로 옮긴다 (InkPouchService).
    // 지갑과 같은 줄이라 정산(주머니 → 잔액)이 한 번에 바뀌고 @Version 이 겹친 정산을 막는다. 기존 지갑에는 비어 있다(null = 0).
    @Column(name = "hunt_pouch")
    private Integer huntPouch;

    public int pouchAmount() {
        return huntPouch == null ? 0 : huntPouch;
    }

    /** 주머니에 넣는다. cap 을 넘는 만큼은 버린다. 실제로 들어간 양을 돌려준다 */
    public int addToPouch(int amount, int cap) {
        int added = Math.max(0, Math.min(amount, cap - pouchAmount()));
        if (added > 0) this.huntPouch = pouchAmount() + added;
        return added;
    }

    /** 주머니를 비운다. 들어 있던 양을 돌려준다 */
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
