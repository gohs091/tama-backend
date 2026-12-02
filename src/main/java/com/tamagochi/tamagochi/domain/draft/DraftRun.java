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

/**
 * 오늘의 드래프트 한 런 (draft-api-note.md): 사용자 · 날짜 · 씨앗 · 고른 계책 · 승패 · 상태.
 * 계책 다섯을 다 고르면 그 순간의 끄적이 + 계책 다섯을 저장본(bag_input, DuelInput JSON)으로 굳혀 그날의 상대 풀에 들어간다 (bag_done_at).
 * 끝(5승 또는 2패)나면 보상 숫자를 정하고(reward_*), 받으면 rewarded_at. 다른 사람이 나를 상대로 둔 판은 이 줄의 승패를 바꾸지 않는다.
 */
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

    /** 런을 연 날 (한국 날짜). 하루 런 수는 이 날짜로 센다 */
    @Column(name = "run_date", nullable = false)
    private LocalDate runDate;

    /** 그날 몇 번째 런 (1부터) */
    @Column(name = "run_no", nullable = false)
    private Integer runNo;

    /** 계책 고르기 씨앗 (날짜로 정한 것: 모두 같은 출발선) */
    @Column(name = "seed", nullable = false)
    private Integer seed;

    /** 런을 열 때의 몸 (세 장이 중간에 바뀌지 않게) */
    @Column(name = "body", length = 20)
    private String body;

    @Column(name = "pet_public_id", length = 32)
    private String petPublicId;

    /** 키운 단계 (0 낙서 · 1 스케치 · 2 완성작) */
    @Column(name = "grown")
    private Integer grown;

    /** 고른 계책 (쉼표, 고른 차례) */
    @Column(name = "picks", length = 300)
    private String picks;

    /** PICKING | READY (가방 완성, 판을 두는 중) | DONE */
    @Column(name = "status", nullable = false, length = 10)
    private String status;

    @Column(name = "wins", nullable = false)
    private Integer wins;
    @Column(name = "losses", nullable = false)
    private Integer losses;

    /** 판마다 승패 (W · L, 판 차례) */
    @Column(name = "record", length = 40)
    private String record;

    /** 이 런에서 만난 상대 런 id (쉼표) */
    @Column(name = "met_run_ids", length = 500)
    private String metRunIds;

    /** 지금 열린 판 (draft_game.id) */
    @Column(name = "game_id")
    private Long gameId;

    /** 가방을 마친 순간의 저장본 (DuelInput JSON: 끄적이 · 계책 다섯 · 작전 · 그림 키). 가방이 들어 있으니 밖으로 그대로 보내지 않는다 */
    @Column(name = "bag_input", columnDefinition = "TEXT")
    private String bagInput;

    /** 가방을 마친 때: 그날의 상대 풀에 들어간 때 */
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

    /** 가방을 마쳤다: 저장본을 굳혀 상대 풀에 들어간다 */
    public void bagDone(String bagInput, String petPublicId, Integer grown, LocalDateTime now) {
        this.bagInput = bagInput;
        this.petPublicId = petPublicId;
        this.grown = grown;
        this.bagDoneAt = now;
        this.status = READY;
        this.updatedAt = now;
    }

    /** 새 판을 열었다 (만난 상대에 넣는다) */
    public void open(Long gameId, Long foeRunId, LocalDateTime now) {
        this.gameId = gameId;
        List<Long> met = metList();
        met.add(foeRunId);
        this.metRunIds = String.join(",", met.stream().map(String::valueOf).toList());
        this.updatedAt = now;
    }

    /** 판이 끝났다. 런이 끝나면 보상 숫자를 정한다 */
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
