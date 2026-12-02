package com.tamagochi.tamagochi.service.draft;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamagochi.tamagochi.domain.draft.DraftGame;
import com.tamagochi.tamagochi.domain.draft.DraftRules;
import com.tamagochi.tamagochi.domain.draft.DraftRun;
import com.tamagochi.tamagochi.domain.duel.engine.DuelInkTable;
import com.tamagochi.tamagochi.domain.duel.engine.DuelManual;
import com.tamagochi.tamagochi.domain.duel.engine.DuelMatchView;
import com.tamagochi.tamagochi.domain.duel.engine.DuelRules;
import com.tamagochi.tamagochi.domain.duel.engine.JudgePlayer;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.draft.DraftGameRepository;
import com.tamagochi.tamagochi.repository.draft.DraftRunRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.repository.user.UserRepository;
import com.tamagochi.tamagochi.service.duel.DuelFighters;
import com.tamagochi.tamagochi.service.duel.DuelInput;
import com.tamagochi.tamagochi.service.duel.DuelMatchMask;
import com.tamagochi.tamagochi.service.duel.DuelMatchService;
import com.tamagochi.tamagochi.service.duel.DuelProfileService;
import com.tamagochi.tamagochi.service.duel.DuelViews;
import com.tamagochi.tamagochi.service.point.PointService;
import com.tamagochi.tamagochi.service.draft.DraftViews.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 오늘의 드래프트 (draft-api-note.md): 하루 런 · 계책 고르기 · 상대 고르기 · 직접 두는 판 · 보상.
 * - 고르기: 칸마다 서버가 세 장을 낸다 (DraftRules.offer: 날짜 씨앗 · 칸 · 몸 · 고른 것). 앱이 보낸 것이 그 셋 중 하나인지 보고 한 장씩 저장한다.
 *   다섯째에 그 순간의 끄적이 + 계책 다섯을 저장본으로 굳혀 상대 풀에 넣는다.
 * - 상대: 가방을 마친 다른 사람의 런 (나 아님 · 이 런에서 만난 런 아님), 그 사람 승수가 내 승수와 가까운 것. 오늘 것이 없으면 최근 며칠. 없으면 409 NO_FOE (만들어 낸 상대 없음).
 * - 판: 씨앗 + 두 저장본 + 내 수 목록만 저장하고, 수가 올 때마다 DuelManual 로 처음부터 다시 돌려 내 차례에서 멈춘다. 상대 쪽은 끄적이 두뇌.
 * - 판 끝 → 내 런에만 승패 (상대 런은 그대로). 5승 또는 2패면 런 끝, 보상은 받기 요청으로 한 번만.
 * 한 런의 일(고르기 · 판 열기 · 수 · 보상)은 런 줄을 잠그고 차례로 한다.
 * 듀얼(tamagotchi.duel.enabled)과 드래프트(tamagotchi.draft.enabled)가 둘 다 켜져 있을 때만 만들어진다.
 */
@Slf4j
@Service
@ConditionalOnProperty(name = {"tamagotchi.duel.enabled", "tamagotchi.draft.enabled"}, havingValue = "true")
public class DraftService {

    static final ObjectMapper JSON = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    /** 드래프트 가방의 작전 (사람 쪽은 직접 두므로 쓰지 않고, 남의 판에서 내 가방을 두뇌가 둘 때 쓴다) */
    static final String PLAN = "allin";
    static final int FOE_PAGE = 30;

    private final DraftRunRepository runs;
    private final DraftGameRepository games;
    private final DuelProfileService profiles;
    private final TamagotchiRepository pets;
    private final UserRepository users;
    private final PointService points;
    private final DraftRules rules;
    private volatile Clock clock;   // 테스트만 useClock 으로 바꾼다
    private final TransactionTemplate tx;
    private final int runsPerDay;

    public DraftService(DraftRunRepository runs, DraftGameRepository games, DuelProfileService profiles, TamagotchiRepository pets,
                        UserRepository users, PointService points, DraftRules rules, Clock clock, PlatformTransactionManager txManager,
                        @Value("${tamagotchi.draft.runs-per-day:1}") int runsPerDay) {
        this.runs = runs;
        this.games = games;
        this.profiles = profiles;
        this.pets = pets;
        this.users = users;
        this.points = points;
        this.rules = rules;
        this.clock = clock;
        this.tx = new TransactionTemplate(txManager);
        this.runsPerDay = Math.max(0, runsPerDay);
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    /** 테스트가 시계를 바꿔 끼운다 */
    Clock clock() {
        return clock;
    }

    void useClock(Clock clock) {
        this.clock = clock;
    }

    // ── 오늘 ──

    public Today today(User user) {
        return tx.execute(st -> {
            LocalDate day = now().toLocalDate();
            DraftRun open = openRun(user.getId());
            int left = runsLeft(user.getId(), day);
            DraftRun run = open;
            if (run == null) {
                Optional<DraftRun> doneToday = runs.findFirstByUserIdAndStatusOrderByFinishedAtDescIdDesc(user.getId(), DraftRun.DONE)
                        .filter(r -> r.getRunDate().equals(day));
                run = doneToday.orElse(null);
            }
            DraftRun lastDone = runs.findFirstByUserIdAndStatusOrderByFinishedAtDescIdDesc(user.getId(), DraftRun.DONE).orElse(null);
            Last last = lastDone == null || (run != null && lastDone.getId().equals(run.getId())) ? null
                    : new Last(lastDone.getRunDate(), lastDone.getWins(), lastDone.getLosses(), nz(lastDone.getRewardInk()), nz(lastDone.getRewardRedInk()));
            String why = null;
            if (open == null) {
                if (left <= 0) why = "NO_RUNS_LEFT";
                else why = petWhy(user);
            }
            boolean canPlay = open == null && why == null;
            return new Today(day, canPlay, why, left, run == null ? null : runView(run), last, rule());
        });
    }

    private Rule rule() {
        return new Rule(rules.picks(), rules.maxWins(), rules.maxLosses(), rules.rewards());
    }

    private int runsLeft(Long userId, LocalDate day) {
        return (int) Math.max(0, runsPerDay - runs.countByUserIdAndRunDate(userId, day));
    }

    private DraftRun openRun(Long userId) {
        List<DraftRun> open = runs.findByUserIdAndStatusNotOrderByIdDesc(userId, DraftRun.DONE);
        return open.isEmpty() ? null : open.get(0);
    }

    /** 지금 끄적이로 드래프트를 못 하는 까닭 (되면 null): NO_PET · EGG */
    private String petWhy(User user) {
        DuelViews.Profile p = profiles.profile(user);
        if (DuelFighters.me(p, DuelInkTable.get()) != null) return null;
        return p.why() != null ? p.why() : "EGG";
    }

    // ── 런 열기 ──

    public Run start(User user) {
        try {
            return tx.execute(st -> runView(startRun(user)));
        } catch (DataIntegrityViolationException e) {
            // 같은 사람이 동시에 두 번 열었다: 먼저 열린 런을 준다
            return tx.execute(st -> {
                DraftRun open = openRun(user.getId());
                if (open == null) throw new CodedException("NO_RUNS_LEFT", "오늘 드래프트를 다 했어요.");
                return runView(open);
            });
        }
    }

    private DraftRun startRun(User user) {
        DraftRun open = openRun(user.getId());
        if (open != null) return open;
        LocalDateTime now = now();
        LocalDate day = now.toLocalDate();
        long used = runs.countByUserIdAndRunDate(user.getId(), day);
        if (used >= runsPerDay) throw new CodedException("NO_RUNS_LEFT", "오늘 드래프트를 다 했어요.");
        DuelViews.Profile p = profiles.profile(user);
        DuelFighters.Me me = DuelFighters.me(p, DuelInkTable.get());
        if (me == null) {
            String why = p.why() != null ? p.why() : "EGG";
            throw new CodedException(why, "NO_PET".equals(why) ? "지금 키우는 끄적이가 없어요." : "알에서 깨어나야 드래프트에 나갈 수 있어요.");
        }
        DraftRun run = new DraftRun(user.getId(), day, (int) used + 1, DraftRules.daySeed(day), me.player().body(),
                p.pet() == null ? null : p.pet().id(), me.grown(), now);
        DraftRun saved = runs.saveAndFlush(run);
        log.info("드래프트 런 시작 - user: {}, run: {}, day: {}", user.getId(), saved.getId(), day);
        return saved;
    }

    // ── 고르기 ──

    public Run pick(User user, Long runId, Integer n, String card) {
        return tx.execute(st -> {
            DraftRun run = lockMine(user, runId);
            List<String> picks = run.pickList();
            if (n == null || n < 0) throw new CodedException("BAD_PICK", "고르기 칸 번호가 없어요.");
            if (n < picks.size()) {
                if (picks.get(n).equals(card)) return runView(run);
                throw new DraftConflict("PICK_MISMATCH", "이미 다른 계책을 골랐어요.", "run", runView(run));
            }
            if (n != picks.size() || picks.size() >= rules.picks()) {
                throw new DraftConflict("PICK_MISMATCH", "지금 고를 칸이 아니에요.", "run", runView(run));
            }
            DraftRules.Offer offer = rules.offer(run.getSeed(), n, run.getBody(), picks);
            if (card == null || !offer.cards().contains(card)) throw new CodedException("NOT_OFFERED", "고를 수 있는 계책이 아니에요.");
            LocalDateTime now = now();
            run.pick(card, now);
            if (run.pickList().size() >= rules.picks()) seal(user, run, now);
            return runView(run);
        });
    }

    /** 가방을 마쳤다: 그 순간의 끄적이 + 계책 다섯을 저장본으로 굳힌다 */
    private void seal(User user, DraftRun run, LocalDateTime now) {
        DuelViews.Profile p = profiles.profile(user);
        DuelFighters.Me me = DuelFighters.me(p, DuelInkTable.get());
        if (me == null) throw new CodedException("EGG", "알에서 깨어나야 드래프트에 나갈 수 있어요.");
        Tamagotchi pet = pets.findActiveByUserId(user.getId()).orElse(null);
        List<DuelInput.LookKey> looks = pet == null ? null : List.of(
                new DuelInput.LookKey(pet.getBabyImageKey(), pet.getBabyFacing()),
                new DuelInput.LookKey(pet.getChildImageKey(), pet.getChildFacing()),
                new DuelInput.LookKey(pet.getAdultImageKey(), pet.getAdultFacing()));
        String name = pet == null || pet.getName() == null ? Tamagotchi.DEFAULT_NAME : pet.getName();
        String petId = p.pet() == null ? null : p.pet().id();
        JudgePlayer player = me.with(run.pickList(), PLAN);
        run.bagDone(write(new DuelInput(petId, name, me.grown(), player, looks)), petId, me.grown(), now);
        log.info("드래프트 가방 완성 - user: {}, run: {}, picks: {}", user.getId(), run.getId(), run.getPicks());
    }

    // ── 판 열기 ──

    public Game game(User user, Long runId) {
        return tx.execute(st -> {
            DraftRun run = lockMine(user, runId);
            if (run.done()) throw new CodedException("RUN_DONE", "오늘 드래프트가 끝났어요.");
            if (run.getBagInput() == null) throw new CodedException("NOT_READY", "계책을 다 고른 뒤에 겨룰 수 있어요.");
            if (run.getGameId() != null) {
                DraftGame open = games.findById(run.getGameId()).orElse(null);
                if (open != null && !open.done()) return gameView(open, run, null);
            }
            DraftRun foe = pickFoe(run);
            if (foe == null) throw new DraftConflict("NO_FOE", "지금 맞붙을 가방이 없어요.", "run", runView(run));
            LocalDateTime now = now();
            int no = (int) games.countByRunId(run.getId()) + 1;
            DraftGame g = games.saveAndFlush(new DraftGame(run.getId(), user.getId(), no, foe.getId(), foe.getUserId(), DuelMatchService.newSeed(),
                    DuelRules.RULE_VERSION, run.getBagInput(), foe.getBagInput(), now));
            run.open(g.getId(), foe.getId(), now);
            log.info("드래프트 판 시작 - user: {}, run: {}, game: {}, foe run: {}", user.getId(), run.getId(), g.getId(), foe.getId());
            return gameView(g, run, null);
        });
    }

    /** 상대 고르기: 오늘 → 최근 며칠. 승수가 가장 가까운 것들 가운데 운으로 하나 (없으면 null) */
    DraftRun pickFoe(DraftRun run) {
        List<Long> met = run.metList();
        met.add(run.getId());
        LocalDate day = now().toLocalDate();
        List<DraftRun> found = foes(run, met, day.atStartOfDay());
        if (found.isEmpty() && rules.lookbackDays() > 0) found = foes(run, met, day.minusDays(rules.lookbackDays()).atStartOfDay());
        if (found.isEmpty()) return null;
        int best = Math.abs(found.get(0).getWins() - run.getWins());
        List<DraftRun> near = new ArrayList<>();
        for (DraftRun r : found) if (Math.abs(r.getWins() - run.getWins()) == best) near.add(r);
        int at = Math.floorMod(DraftRules.mix(run.getId().intValue(), run.metList().size(), 505), near.size());
        return near.get(at);
    }

    private List<DraftRun> foes(DraftRun run, List<Long> met, LocalDateTime from) {
        List<DraftRun> out = new ArrayList<>();
        for (DraftRun r : runs.foes(from, now(), run.getUserId(), met, run.getWins(), PageRequest.of(0, FOE_PAGE))) {
            if (read(r.getBagInput()) != null) out.add(r);
        }
        return out;
    }

    // ── 판 보기 · 한 수 ──

    public Game view(User user, Long gameId) {
        return tx.execute(st -> {
            DraftGame g = mineGame(user, gameId);
            DraftRun run = runs.findById(g.getRunId()).orElseThrow();
            int k = g.moveCodes().size();
            return gameView(g, run, k - 1);
        });
    }

    public Game move(User user, Long gameId, Integer k, String move) {
        return tx.execute(st -> {
            // 런을 먼저 잠그고 판을 읽는다 (같은 판에 수가 둘 겹치면 뒤의 것은 앞의 것이 적은 수를 본다)
            Long runId = gameId == null ? null : games.runIdOf(gameId, user.getId()).orElse(null);
            if (runId == null) throw new CodedException("NOT_FOUND", "판을 찾을 수 없어요.");
            DraftRun run = runs.lockById(runId).orElseThrow();
            DraftGame g = mineGame(user, gameId);
            List<DuelManual.Move> moves = movesOf(g);
            if (k == null || k < 0 || k > moves.size()) {
                throw new DraftConflict("MOVE_MISMATCH", "수 번호가 맞지 않아요.", "game", gameView(g, run, moves.size() - 1));
            }
            if (k < moves.size()) {
                if (moves.get(k).sameAs(move)) return gameView(g, run, k);
                throw new DraftConflict("MOVE_MISMATCH", "이미 다른 수를 두었어요.", "game", gameView(g, run, moves.size() - 1));
            }
            if (g.done()) throw new CodedException("GAME_DONE", "이미 끝난 판이에요.");
            Sides s = sides(g);
            DuelManual.State before = play(g, s, moves);
            if (before.done()) {   // 수를 받기 전에 이미 끝나 있다 (끝을 적지 못한 판): 지금 적는다
                finish(g, run, before);
                throw new CodedException("GAME_DONE", "이미 끝난 판이에요.");
            }
            DuelManual.Move m = DuelManual.accept(before.now(), move);
            if (m == null) throw new CodedException("BAD_MOVE", "지금 둘 수 없는 수예요.");
            moves.add(m);
            LocalDateTime now = now();
            g.addMove(m.code(), now);
            DuelManual.State after = play(g, s, moves);
            if (after.done()) finish(g, run, after);
            return gameView(g, run, after, s, k);
        });
    }

    private void finish(DraftGame g, DraftRun run, DuelManual.State st) {
        LocalDateTime now = now();
        DuelMatchView.Result r = st.match().result();
        g.finish(r.winner(), r.turns(), r.life()[0], r.life()[1], now);
        if (run.getId().equals(g.getRunId()) && !run.done()) run.gameOver(r.winner() == 0, rules, now);
        log.info("드래프트 판 끝 - user: {}, run: {}, game: {}, won: {}, record: {}", g.getUserId(), run.getId(), g.getId(), r.winner() == 0, run.getRecord());
    }

    private record Sides(DuelInput me, DuelInput foe) {}

    private static Sides sides(DraftGame g) {
        DuelInput me = read(g.getMyInput()), foe = read(g.getFoeInput());
        if (me == null || foe == null) throw new IllegalStateException("드래프트 판의 저장본을 읽지 못했어요.");
        return new Sides(me, foe);
    }

    private static DuelManual.State play(DraftGame g, Sides s, List<DuelManual.Move> moves) {
        return DuelManual.draft("draft-" + g.getId(), s.me().player(), s.foe().player(), s.me().face(), s.foe().face(), g.getSeed(), moves);
    }

    private static List<DuelManual.Move> movesOf(DraftGame g) {
        List<DuelManual.Move> out = new ArrayList<>();
        for (String c : g.moveCodes()) out.add(DuelManual.Move.parse(c));
        return out;
    }

    private Game gameView(DraftGame g, DraftRun run, Integer eventsFrom) {
        Sides s = sides(g);
        return gameView(g, run, play(g, s, movesOf(g)), s, eventsFrom);
    }

    private Game gameView(DraftGame g, DraftRun run, DuelManual.State st, Sides s, Integer eventsFrom) {
        DuelMatchView.Match shown = DuelMatchMask.forViewer(st.match(), 0);
        DraftRun foeRun = runs.findById(g.getFoeRunId()).orElse(null);
        String nick = users.findById(g.getFoeUserId()).map(User::getNickname).orElse(null);
        List<Look> looks = new ArrayList<>();
        for (DuelMatchView.Look l : s.foe().face().looks()) looks.add(new Look(l.image(), l.facing()));
        Foe foe = new Foe(nick, s.foe().name(), s.foe().grown(), looks, foeRun == null ? null : foeRun.getBagDoneAt(), foeRun == null ? 0 : foeRun.getWins());
        int k = g.moveCodes().size();
        boolean done = st.done();
        return new Game(g.getId(), g.getRunId(), g.getGameNo(), foe, k, done, done ? st.winner() == 0 : null, shown, st.now(),
                st.eventsFrom(eventsFrom == null ? -1 : eventsFrom), runView(run));
    }

    // ── 보상 ──

    public RewardResult reward(User user, Long runId, String requestId) {
        if (requestId == null || requestId.isBlank() || requestId.length() > 64) throw new CodedException("BAD_REQUEST_ID", "요청 번호가 없어요.");
        String rid = requestId.trim();
        return tx.execute(st -> {
            DraftRun run = lockMine(user, runId);
            if (!run.done()) throw new CodedException("NOT_DONE", "드래프트가 끝나야 보상을 받아요.");
            int ink = nz(run.getRewardInk()), red = nz(run.getRewardRedInk());
            if (run.getRewardedAt() != null) return new RewardResult(run.getId(), ink, red, !rid.equals(run.getRewardRequestId()));
            if (ink > 0) points.earnOnce(user, ink, "draft-run-" + run.getId() + "-ink", false);
            if (red > 0) points.earnOnce(user, red, "draft-run-" + run.getId() + "-red", true);
            run.rewarded(rid, now());
            log.info("드래프트 보상 - user: {}, run: {}, wins: {}, ink: {}, red: {}", user.getId(), run.getId(), run.getWins(), ink, red);
            return new RewardResult(run.getId(), ink, red, false);
        });
    }

    // ── 모양 ──

    private DraftRun lockMine(User user, Long runId) {
        if (runId == null) throw new CodedException("NOT_FOUND", "드래프트를 찾을 수 없어요.");
        DraftRun run = runs.lockById(runId).orElse(null);
        if (run == null || !run.getUserId().equals(user.getId())) throw new CodedException("NOT_FOUND", "드래프트를 찾을 수 없어요.");
        return run;
    }

    private DraftGame mineGame(User user, Long gameId) {
        DraftGame g = gameId == null ? null : games.findById(gameId).orElse(null);
        if (g == null || !g.getUserId().equals(user.getId())) throw new CodedException("NOT_FOUND", "판을 찾을 수 없어요.");
        return g;
    }

    Run runView(DraftRun r) {
        List<String> picks = r.pickList();
        String status = r.done() ? DraftRun.DONE : picks.size() < rules.picks() || r.getBagInput() == null ? DraftRun.PICKING
                : r.getGameId() != null ? "PLAYING" : DraftRun.READY;
        Offer offer = null;
        if (DraftRun.PICKING.equals(status) && picks.size() < rules.picks()) {
            DraftRules.Offer o = rules.offer(r.getSeed(), picks.size(), r.getBody(), picks);
            offer = new Offer(o.n(), o.tier().name(), o.cards());
        }
        RunReward reward = r.done() ? new RunReward(nz(r.getRewardInk()), nz(r.getRewardRedInk()), r.getRewardedAt() != null) : null;
        return new Run(r.getId(), r.getRunDate(), status, picks, offer, r.recordList(), r.getWins(), r.getLosses(), r.getGameId(), reward, new Me(r.getGrown()));
    }

    private static int nz(Integer v) {
        return v == null ? 0 : v;
    }

    static String write(DuelInput in) {
        try {
            return JSON.writeValueAsString(in);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("드래프트 저장본을 적지 못함", e);
        }
    }

    static DuelInput read(String json) {
        if (json == null) return null;
        try {
            return JSON.readValue(json, DuelInput.class);
        } catch (JsonProcessingException e) {
            log.warn("드래프트 저장본을 읽지 못함", e);
            return null;
        }
    }
}
