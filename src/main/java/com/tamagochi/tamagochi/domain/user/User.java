package com.tamagochi.tamagochi.domain.user;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Builder
@AllArgsConstructor
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String tossUserId;

    @Column(nullable = false)
    private String nickname;

    @Column(name = "user_code", length = 8, unique = true)
    private String userCode;

    @CreationTimestamp
    private LocalDateTime createdAt;

    @Column(name = "push_agreed")
    private Boolean pushAgreed;

    public void changePushAgreed(boolean agreed) {
        this.pushAgreed = agreed;
    }

    public boolean isPushAgreed() {
        return Boolean.TRUE.equals(this.pushAgreed);
    }

    public void assignUserCode(String code) {
        if (this.userCode != null) throw new IllegalStateException("유저 코드는 바꿀 수 없어요.");
        this.userCode = code;
    }

    public void changeNickname(String nickname) {
        this.nickname = nickname;
    }

    public static final String WITHDRAWN_NICKNAME = "탈퇴한 사용자";
    public static final String WITHDRAWN_PREFIX = "withdrawn_";

    @Column(name = "withdrawn_at")
    private LocalDateTime withdrawnAt;

    public boolean isWithdrawn() {
        return this.withdrawnAt != null;
    }

    public void withdraw(LocalDateTime now) {
        if (isWithdrawn()) throw new IllegalStateException("이미 탈퇴한 유저예요.");
        this.tossUserId = WITHDRAWN_PREFIX + this.id + "_" + now.atZone(java.time.ZoneId.of("Asia/Seoul")).toEpochSecond();
        this.nickname = WITHDRAWN_NICKNAME;
        this.pushAgreed = false;
        this.withdrawnAt = now;
    }
}
