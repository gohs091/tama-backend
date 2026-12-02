package com.tamagochi.tamagochi.domain.draft;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 드래프트 런 안의 한 판 (직접 두기). 판 상태는 "씨앗 + 두 저장본 + 내가 둔 수 목록"이다: 수가 올 때마다 엔진을 처음부터 다시 돌려
 * 내 차례에서 멈춘다 (DuelManual). 턴 기록 · 엔진 상태는 적지 않는다. 결과(이긴 쪽 · 턴 수 · 남은 하트)는 끝날 때 따로 적는다.
 * 나는 늘 0번 쪽(앞자리), 상대 가방(foe_input)은 상대 런이 가방을 마친 순간의 저장본 그대로.
 */
@Entity
@Table(name = "draft_game",
        uniqueConstraints = @UniqueConstraint(name = "uk_draft_game_no", columnNames = {"run_id", "game_no"}),
        indexes = @Index(name = "idx_draft_game_user", columnList = "user_id, created_at"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DraftGame {

    public static final String PLAYING = "PLAYING";
    public static final String DONE = "DONE";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "run_id", nullable = false)
    private Long runId;
    @Column(name = "user_id", nullable = false)
    private Long userId;
    /** 이 런의 몇 번째 판 (1부터) */
    @Column(name = "game_no", nullable = false)
    private Integer gameNo;

    @Column(name = "foe_run_id", nullable = false)
    private Long foeRunId;
    @Column(name = "foe_user_id", nullable = false)
    private Long foeUserId;

    /** 판 번호 (판정의 난수 씨앗, 1 ~ 10억) */
    @Column(name = "seed", nullable = false)
    private Integer seed;
    /** 판정 규칙 판 (DuelRules.RULE_VERSION) */
    @Column(name = "rule_version", nullable = false, length = 20)
    private String ruleVersion;

    @Column(name = "my_input", nullable = false, columnDefinition = "TEXT")
    private String myInput;
    @Column(name = "foe_input", nullable = false, columnDefinition = "TEXT")
    private String foeInput;

    /** 내가 둔 수 (DuelManual.Move.code, 세미콜론) */
    @Column(name = "moves", columnDefinition = "TEXT")
    private String moves;

    /** PLAYING | DONE */
    @Column(name = "status", nullable = false, length = 10)
    private String status;

    /** 0 = 나 · 1 = 상대 */
    @Column(name = "winner")
    private Integer winner;
    @Column(name = "turns")
    private Integer turns;
    @Column(name = "life_me")
    private Integer lifeMe;
    @Column(name = "life_foe")
    private Integer lifeFoe;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    public DraftGame(Long runId, Long userId, int gameNo, Long foeRunId, Long foeUserId, int seed, String ruleVersion,
                     String myInput, String foeInput, LocalDateTime now) {
        this.runId = runId;
        this.userId = userId;
        this.gameNo = gameNo;
        this.foeRunId = foeRunId;
        this.foeUserId = foeUserId;
        this.seed = seed;
        this.ruleVersion = ruleVersion;
        this.myInput = myInput;
        this.foeInput = foeInput;
        this.moves = "";
        this.status = PLAYING;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public List<String> moveCodes() {
        return moves == null || moves.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(moves.split(";")));
    }

    public boolean done() {
        return DONE.equals(status);
    }

    public void addMove(String code, LocalDateTime now) {
        List<String> m = moveCodes();
        m.add(code);
        this.moves = String.join(";", m);
        this.updatedAt = now;
    }

    public void finish(int winner, int turns, int lifeMe, int lifeFoe, LocalDateTime now) {
        this.status = DONE;
        this.winner = winner;
        this.turns = turns;
        this.lifeMe = lifeMe;
        this.lifeFoe = lifeFoe;
        this.finishedAt = now;
        this.updatedAt = now;
    }
}
