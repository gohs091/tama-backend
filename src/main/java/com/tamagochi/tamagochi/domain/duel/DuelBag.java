package com.tamagochi.tamagochi.domain.duel;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 끄적이 하나의 듀얼 가방: 주머니 다섯(스티커 id, 빈 칸은 null)과 작전(프리셋 id). 끄적이(pet_public_id)마다 한 줄.
 * 다시 시작 · 다시 그리기로 끄적이가 바뀌면 새 끄적이는 빈 가방에서 시작한다 (예전 줄은 그대로 남는다).
 * 서버는 저장할 때 "표에 있는 스티커인가 · 가진 스티커인가 · 가진 수보다 많이 넣지 않았나"만 본다 (DuelBagService).
 */
@Entity
@Table(name = "duel_bag",
        uniqueConstraints = @UniqueConstraint(name = "uk_duel_bag_pet", columnNames = {"pet_public_id"}),
        indexes = @Index(name = "idx_duel_bag_user", columnList = "user_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DuelBag {

    public static final int SIZE = 5;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "pet_public_id", nullable = false, length = 32)
    private String petPublicId;

    @Column(name = "pocket1", length = 40)
    private String pocket1;
    @Column(name = "pocket2", length = 40)
    private String pocket2;
    @Column(name = "pocket3", length = 40)
    private String pocket3;
    @Column(name = "pocket4", length = 40)
    private String pocket4;
    @Column(name = "pocket5", length = 40)
    private String pocket5;

    /** 작전 프리셋 id (예: allin · save · counter). 없으면 null */
    @Column(name = "plan_id", length = 20)
    private String planId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public DuelBag(Long userId, String petPublicId, LocalDateTime now) {
        this.userId = userId;
        this.petPublicId = petPublicId;
        this.createdAt = now;
        this.updatedAt = now;
    }

    /** 주머니 다섯 (빈 칸 null), 순서 그대로 */
    public List<String> pockets() {
        return new ArrayList<>(Arrays.asList(pocket1, pocket2, pocket3, pocket4, pocket5));
    }

    /** 통째로 바꾼다. pockets 는 길이 SIZE (검사는 부르는 쪽이 한다) */
    public void replace(List<String> pockets, String planId, LocalDateTime now) {
        this.pocket1 = pockets.get(0);
        this.pocket2 = pockets.get(1);
        this.pocket3 = pockets.get(2);
        this.pocket4 = pockets.get(3);
        this.pocket5 = pockets.get(4);
        this.planId = planId;
        this.updatedAt = now;
    }
}
