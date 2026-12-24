package com.tamagochi.tamagochi.domain.draft;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@Entity
@Table(name = "draft_run",
        uniqueConstraints = @UniqueConstraint(name = "uk_draft_run_day", columnNames = {"user_id", "run_date", "run_no"}),
        indexes = {@Index(name = "idx_draft_run_user", columnList = "user_id, created_at"),
                   @Index(name = "idx_draft_run_pool", columnList = "bag_done_at")})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DraftRun {

    public static final String PICKING = "PICKING";
    public static final String READY = "READY";
    public static final String DONE = "DONE";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "run_date", nullable = false)
    private LocalDate runDate;

    @Column(name = "run_no", nullable = false)
    private Integer runNo;

    @Column(name = "seed", nullable = false)
    private Integer seed;

    @Column(name = "body", length = 20)
    private String body;

    @Column(name = "pet_public_id", length = 32)
    private String petPublicId;

    @Column(name = "grown")
    private Integer grown;

    @Column(name = "picks", length = 300)
    private String picks;

    @Column(name = "status", nullable = false, length = 10)
    private String status;

    @Column(name = "wins", nullable = false)
    private Integer wins;
    @Column(name = "losses", nullable = false)
    private Integer losses;

    @Column(name = "record", length = 40)
    private String record;

    @Column(name = "met_run_ids", length = 500)
    private String metRunIds;

    @Column(name = "game_id")
    private Long gameId;

    @Column(name = "bag_input", columnDefinition = "TEXT")
    private String bagInput;

    @Column(name = "bag_done_at")
    private LocalDateTime bagDoneAt;

    @Column(name = "reward_ink")
    private Integer rewardInk;
    @Column(name = "reward_red_ink")
    private Integer rewardRedInk;
    @Column(name = "reward_request_id", length = 64)
    private String rewardRequestId;
    @Column(name = "rewarded_at")
    private LocalDateTime rewardedAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    public DraftRun(Long userId, LocalDate runDate, int runNo, int seed, String body, String petPublicId, Integer grown, LocalDateTime now) {
        this.userId = userId;
        this.runDate = runDate;
        this.runNo = runNo;
        this.seed = seed;
        this.body = body;
        this.petPublicId = petPublicId;
        this.grown = grown;
        this.picks = "";
        this.status = PICKING;
        this.wins = 0;
        this.losses = 0;
        this.record = "";
        this.metRunIds = "";
        this.createdAt = now;
        this.updatedAt = now;
    }

    public List<String> pickList() {
        return split(picks);
    }

    public List<Long> metList() {
        List<Long> out = new ArrayList<>();
        for (String s : split(metRunIds)) out.add(Long.parseLong(s));
        return out;
    }

    public List<String> recordList() {
        List<String> out = new ArrayList<>();
        for (char c : (record == null ? "" : record).toCharArray()) out.add(String.valueOf(c));
        return out;
    }

    private static List<String> split(String s) {
        return s == null || s.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(s.split(",")));
    }

    public boolean done() {
        return DONE.equals(status);
    }

    public void pick(String card, LocalDateTime now) {
        List<String> p = pickList();
        p.add(card);
        this.picks = String.join(",", p);
        this.updatedAt = now;
    }

    public void bagDone(String bagInput, String petPublicId, Integer grown, LocalDateTime now) {
        this.bagInput = bagInput;
        this.petPublicId = petPublicId;
        this.grown = grown;
        this.bagDoneAt = now;
        this.status = READY;
        this.updatedAt = now;
    }

    public void open(Long gameId, Long foeRunId, LocalDateTime now) {
        this.gameId = gameId;
        List<Long> met = metList();
        met.add(foeRunId);
        this.metRunIds = String.join(",", met.stream().map(String::valueOf).toList());
        this.updatedAt = now;
    }

    public void gameOver(boolean won, DraftRules rules, LocalDateTime now) {
        this.gameId = null;
        if (won) wins++;
        else losses++;
        this.record = (record == null ? "" : record) + (won ? "W" : "L");
        if (wins >= rules.maxWins() || losses >= rules.maxLosses()) {
            this.status = DONE;
            this.finishedAt = now;
            DraftRules.Reward r = rules.reward(wins);
            this.rewardInk = r.ink();
            this.rewardRedInk = r.redInk();
        }
        this.updatedAt = now;
    }

    public void rewarded(String requestId, LocalDateTime now) {
        this.rewardRequestId = requestId;
        this.rewardedAt = now;
        this.updatedAt = now;
    }
}
