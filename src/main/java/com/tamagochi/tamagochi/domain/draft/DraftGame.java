package com.tamagochi.tamagochi.domain.draft;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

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
    @Column(name = "game_no", nullable = false)
    private Integer gameNo;

    @Column(name = "foe_run_id", nullable = false)
    private Long foeRunId;
    @Column(name = "foe_user_id", nullable = false)
    private Long foeUserId;

    @Column(name = "seed", nullable = false)
    private Integer seed;
    @Column(name = "rule_version", nullable = false, length = 20)
    private String ruleVersion;

    @Column(name = "my_input", nullable = false, columnDefinition = "TEXT")
    private String myInput;
    @Column(name = "foe_input", nullable = false, columnDefinition = "TEXT")
    private String foeInput;

    @Column(name = "moves", columnDefinition = "TEXT")
    private String moves;

    @Column(name = "status", nullable = false, length = 10)
    private String status;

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
