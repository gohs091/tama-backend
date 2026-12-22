package com.tamagochi.tamagochi.service.duel;

import com.tamagochi.tamagochi.domain.duel.DuelLeague;
import com.tamagochi.tamagochi.domain.duel.DuelLeagueEntry;
import com.tamagochi.tamagochi.domain.duel.DuelLeagueGame;
import com.tamagochi.tamagochi.domain.duel.DuelMatch;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.duel.DuelLeagueEntryRepository;
import com.tamagochi.tamagochi.repository.duel.DuelLeagueGameRepository;
import com.tamagochi.tamagochi.repository.duel.DuelLeagueRepository;
import com.tamagochi.tamagochi.repository.user.UserRepository;
import com.tamagochi.tamagochi.repository.point.PointWalletRepository;
import com.tamagochi.tamagochi.service.point.PointService;
import org.springframework.beans.factory.annotation.Value;
import com.tamagochi.tamagochi.service.duel.DuelLeagueViews.*;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@ConditionalOnProperty(name = {"tamagotchi.duel.enabled", "tamagotchi.duel.league-enabled"}, havingValue = "true")
public class DuelLeagueService {

    public static final int CAP = 32;
    public static final LocalTime START = LocalTime.of(21, 0);
    static final int RECENT = 5;
    static final int MAX_TRIES = 3;

    private final DuelLeagueRepository leagues;
    private final DuelLeagueEntryRepository entries;
    private final DuelLeagueGameRepository games;
    private final UserRepository users;
    private final DuelMatchBook book;
    private volatile Clock clock;
    private final TransactionTemplate tx;
    private final ExecutorService runner;
    private final SecureRandom random = new SecureRandom();
    private final Map<Long, Integer> tries = new ConcurrentHashMap<>();
    private final PointService pointService;
    private final PointWalletRepository wallets;
    private final int prizeInk, prizeRedInk;

    @Autowired
    public DuelLeagueService(DuelLeagueRepository leagues, DuelLeagueEntryRepository entries, DuelLeagueGameRepository games,
                             UserRepository users, DuelMatchBook book, Clock clock, PlatformTransactionManager txManager,
                             PointService pointService, PointWalletRepository wallets,
                             @Value("${tamagotchi.duel.league-prize-ink:1000}") int prizeInk,
                             @Value("${tamagotchi.duel.league-prize-red-ink:10}") int prizeRedInk) {
        this.pointService = pointService;
        this.wallets = wallets;
        this.prizeInk = prizeInk;
        this.prizeRedInk = prizeRedInk;
        this.leagues = leagues;
        this.entries = entries;
        this.games = games;
        this.users = users;
        this.book = book;
        this.clock = clock;
        this.tx = new TransactionTemplate(txManager);
        this.runner = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(100), r -> {
            Thread t = new Thread(r, "duel-league");
            t.setDaemon(true);
            return t;
        });
    }

    @PreDestroy
    void stop() {
        runner.shutdown();
        try {
            runner.awaitTermination(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    void useClock(Clock clock) {
        this.clock = clock;
    }

    Clock clock() {
        return clock;
    }

    static LocalDate leagueDay(LocalDateTime now) {
        return now.toLocalTime().isBefore(START) ? now.toLocalDate() : now.toLocalDate().plusDays(1);
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    private Optional<DuelLeague> current(LocalDate day) {
        for (DuelLeague l : leagues.findByLeagueDayOrderByRoundNoAsc(day)) {
            if (l.open() && entries.countByLeagueId(l.getId()) < l.getCap()) return Optional.of(l);
        }
        return Optional.empty();
    }

    private Optional<DuelLeagueEntry> myOpenEntry(Long userId) {
        for (DuelLeagueEntry e : entries.findByUserIdOrderByIdDesc(userId, PageRequest.of(0, RECENT))) {
            if (leagues.findById(e.getLeagueId()).map(DuelLeague::open).orElse(false)) return Optional.of(e);
        }
        return Optional.empty();
    }

    public LeagueToday today(User user) {
        return tx.execute(s -> todayTx(user));
    }

    private LeagueToday todayTx(User user) {
        LocalDateTime now = now();
        LocalDate day = leagueDay(now);
        Optional<DuelLeagueEntry> mine = myOpenEntry(user.getId());
        DuelLeague league = mine.flatMap(e -> leagues.findById(e.getLeagueId())).orElseGet(() -> current(day).orElse(null));
        int round;
        if (league != null) round = league.getRoundNo();
        else round = leagues.findByLeagueDayOrderByRoundNoAsc(day).stream().mapToInt(DuelLeague::getRoundNo).max().orElse(0) + 1;
        DuelMatchBook.Ready ready = book.ready(user);
        List<LeagueRecent> recent = new ArrayList<>();
        for (DuelLeagueEntry e : entries.findByUserIdOrderByIdDesc(user.getId(), PageRequest.of(0, RECENT + 1))) {
            DuelLeague l = leagues.findById(e.getLeagueId()).orElse(null);
            if (l == null || l.open() || recent.size() >= RECENT) continue;
            recent.add(new LeagueRecent(l.getId(), l.getLeagueDay(), l.getRoundNo(), l.getStatus(), l.getReason(), l.getEntrants(),
                    e.getFinalRank(), e.getDropped(), l.getStartedAt(), e.getId().equals(l.getPrizeEntryId()) ? prizeView(l, e.getEntryNo()) : null));
        }
        return new LeagueToday(league != null ? league.getLeagueDay() : day, round, league == null ? null : league.getId(), DuelLeague.OPEN, CAP,
                league == null ? 0 : (int) entries.countByLeagueId(league.getId()), league != null ? league.getStartsAt() : day.atTime(START),
                mine.isPresent(), ready.ok(), ready.need(), recent);
    }

    private enum Entered { ENTERED, FULL, ALREADY, RETRY }

    public LeagueToday enter(User user) {
        DuelMatchBook.Ready ready = book.ready(user);
        if (!ready.ok()) throw new CodedException(ready.need(), needMessage(ready.need()));
        for (int attempt = 0; attempt < 8; attempt++) {
            Long leagueId = openLeagueId(leagueDay(now()));
            if (leagueId == null) continue;
            Entered r = tx.execute(s -> enterTx(user.getId(), leagueId));
            if (r == Entered.RETRY) continue;
            if (r == Entered.FULL) kick(leagueId);
            return today(user);
        }
        throw new IllegalStateException("대회 신청이 몰려 받지 못했어요. 잠시 뒤에 다시 해 주세요.");
    }

    private Long openLeagueId(LocalDate day) {
        Long id = tx.execute(s -> current(day).map(DuelLeague::getId).orElse(null));
        if (id != null) return id;
        try {
            return tx.execute(s -> {
                int round = leagues.findByLeagueDayOrderByRoundNoAsc(day).stream().mapToInt(DuelLeague::getRoundNo).max().orElse(0) + 1;
                return leagues.saveAndFlush(new DuelLeague(day, round, random.nextLong(), CAP, day.atTime(START), now())).getId();
            });
        } catch (DataIntegrityViolationException e) {
            return null;
        }
    }

    private Entered enterTx(Long userId, Long leagueId) {
        DuelLeague l = leagues.lockById(leagueId).orElse(null);
        if (l == null || !l.open()) return Entered.RETRY;
        if (entries.findByLeagueIdAndUserId(leagueId, userId).isPresent()) return Entered.ALREADY;
        if (myOpenEntry(userId).isPresent()) return Entered.ALREADY;
        long count = entries.countByLeagueId(leagueId);
        if (count >= l.getCap()) return Entered.RETRY;
        entries.save(new DuelLeagueEntry(leagueId, userId, now()));
        return count + 1 >= l.getCap() ? Entered.FULL : Entered.ENTERED;
    }

    public LeagueToday cancel(User user) {
        Boolean done = tx.execute(s -> {
            DuelLeagueEntry e = myOpenEntry(user.getId()).orElse(null);
            if (e == null) return false;
            DuelLeague l = leagues.lockById(e.getLeagueId()).orElse(null);
            if (l == null || !l.open()) return false;
            entries.delete(e);
            return true;
        });
        if (!Boolean.TRUE.equals(done)) throw new CodedException("NOT_ENTERED", "취소할 신청이 없어요. 이미 출발한 대회는 취소할 수 없어요.");
        return today(user);
    }

    static String needMessage(String need) {
        return switch (need) {
            case "NO_PET" -> "끄적이가 있어야 대회에 나갈 수 있어요.";
            case "EGG" -> "알에서 깨어나야 대회에 나갈 수 있어요.";
            default -> "가방 주머니 다섯을 다 채워야 대회에 나갈 수 있어요.";
        };
    }

    private void kick(Long leagueId) {
        try {
            runner.execute(() -> runDue(leagueId));
        } catch (RuntimeException e) {
            log.warn("대회 출발을 넣지 못함 (다음 점검에서 한다) - league: {}", leagueId, e);
        }
    }

    @Scheduled(fixedDelayString = "${tamagotchi.duel.league-sweep-ms:30000}", initialDelayString = "${tamagotchi.duel.league-sweep-initial-ms:20000}")
    public void sweep() {
        try {
            for (DuelLeague l : leagues.findByStatusOrderByIdAsc(DuelLeague.OPEN)) runDue(l.getId());
            for (DuelLeague l : leagues.findByStatusOrderByIdAsc(DuelLeague.RUNNING)) runDue(l.getId());
            for (DuelLeague l : leagues.findByPrizeStateOrderByIdAsc(DuelLeague.PRIZE_PENDING)) payPrize(l.getId());
        } catch (Exception e) {
            log.warn("대회 점검 실패", e);
        }
    }

    public synchronized void runDue(Long leagueId) {
        try {
            tx.executeWithoutResult(s -> departTx(leagueId));
        } catch (Exception e) {
            log.warn("대회 출발 실패 (다음 점검에서 다시) - league: {}", leagueId, e);
            return;
        }
        try {
            tx.executeWithoutResult(s -> playTx(leagueId));
            tries.remove(leagueId);
        } catch (Exception e) {
            int n = tries.merge(leagueId, 1, Integer::sum);
            log.error("대회 계산 실패 {}번째 - league: {}", n, leagueId, e);
            if (n >= MAX_TRIES) {
                tx.executeWithoutResult(s -> leagues.lockById(leagueId).ifPresent(l -> {
                    if (DuelLeague.RUNNING.equals(l.getStatus())) l.fail(now());
                }));
                tries.remove(leagueId);
            }
            return;
        }
        payPrize(leagueId);
    }

    static String prizeKey(Long leagueId, boolean redInk) {
        return "league-prize-" + leagueId + (redInk ? "-red" : "-ink");
    }

    public synchronized void payPrize(Long leagueId) {
        try {
            tx.executeWithoutResult(s -> payPrizeTx(leagueId));
        } catch (Exception e) {
            log.warn("대회 우승 보상 지급 실패 (다음 점검에서 다시) - league: {}", leagueId, e);
        }
    }

    private void payPrizeTx(Long leagueId) {
        DuelLeague l = leagues.lockById(leagueId).orElse(null);
        if (l == null || !l.prizePending()) return;
        LocalDateTime now = now();
        Long userId = entries.findById(l.getPrizeEntryId()).map(DuelLeagueEntry::getUserId).orElse(null);
        User user = userId == null ? null : users.findById(userId).orElse(null);
        if (user == null) {
            l.prizeSkipped("NO_USER", now);
            log.warn("대회 우승 보상을 주지 못함 (받는 사람 없음) - league: {}, entry: {}", leagueId, l.getPrizeEntryId());
            return;
        }
        if (wallets.findByUserId(user.getId()).isEmpty()) {
            l.prizeSkipped("NO_WALLET", now);
            log.warn("대회 우승 보상을 주지 못함 (지갑 없음) - league: {}, user: {}", leagueId, user.getId());
            return;
        }
        if (l.getPrizeInk() > 0) pointService.earnOnce(user, l.getPrizeInk(), prizeKey(leagueId, false), false);
        if (l.getPrizeRedInk() > 0) pointService.earnOnce(user, l.getPrizeRedInk(), prizeKey(leagueId, true), true);
        l.prizePaid(now);
        log.info("대회 우승 보상 - league: {}, user: {}, 검은 잉크 {}, 붉은 잉크 {}", leagueId, user.getId(), l.getPrizeInk(), l.getPrizeRedInk());
    }

    synchronized void departOnly(Long leagueId) {
        tx.executeWithoutResult(s -> departTx(leagueId));
    }

    private void departTx(Long leagueId) {
        DuelLeague l = leagues.lockById(leagueId).orElse(null);
        if (l == null || !l.open()) return;
        List<DuelLeagueEntry> list = entries.findByLeagueIdOrderByIdAsc(leagueId);
        LocalDateTime now = now();
        boolean full = list.size() >= l.getCap();
        if (!full && now.isBefore(l.getStartsAt())) return;
        int no = 0;
        for (DuelLeagueEntry e : list) {
            DuelMatchBook.Ready r = book.ready(e.getUserId());
            if (r.ok()) e.snapshot(r.input().petId(), DuelMatchBook.write(r.input()), ++no);
            else e.drop(r.need());
        }
        String by = full ? "FULL" : "CLOCK";
        if (no < 2) {
            l.depart(no, null, 0, 0, by, now);
            log.info("대회 열리지 않음 (2명 아래) - league: {}, 신청 {}명, 나갈 수 있는 {}명", leagueId, list.size(), no);
            return;
        }
        DuelLeaguePlan.Format f = DuelLeaguePlan.Format.of(no);
        l.depart(no, f.kind(), f.swissRounds(), f.cut(), by, now);
        log.info("대회 출발 - league: {}, {}명, {}", leagueId, no, by);
    }

    private void playTx(Long leagueId) {
        DuelLeague l = leagues.lockById(leagueId).orElse(null);
        if (l == null || !DuelLeague.RUNNING.equals(l.getStatus())) return;
        List<DuelLeagueEntry> in = new ArrayList<>(entries.findByLeagueIdOrderByIdAsc(leagueId).stream().filter(e -> e.getEntryNo() != null).toList());
        in.sort(Comparator.comparingInt(DuelLeagueEntry::getEntryNo));
        int n = in.size();
        DuelInput[] inputs = new DuelInput[n];
        for (int k = 0; k < n; k++) {
            inputs[k] = DuelMatchBook.read(in.get(k).getSnapshot());
            if (inputs[k] == null) throw new IllegalStateException("대회 저장본을 읽지 못함: entry " + in.get(k).getId());
        }
        DuelLeaguePlan.Outcome o = DuelLeaguePlan.run(n, l.getSeed(), (a, b, seed) -> {
            DuelMatchService.Outcome r = DuelMatchService.play(inputs[a].player(), inputs[b].player(), inputs[a].face(), inputs[b].face(), seed);
            return new DuelLeaguePlan.Result(r.winner(), r.life()[0], r.life()[1], r);
        });
        LocalDateTime now = now();
        for (DuelLeaguePlan.Game g : o.games()) {
            DuelLeagueEntry a = in.get(g.a());
            if (g.bye()) {
                games.save(new DuelLeagueGame(leagueId, g.stage(), g.round(), g.table(), a.getId(), null, null, a.getId(), null, null, now));
                continue;
            }
            DuelLeagueEntry b = in.get(g.b());
            DuelMatch m = book.save(DuelMatch.LEAGUE, a.getUserId(), inputs[g.a()], b.getUserId(), inputs[g.b()],
                    (DuelMatchService.Outcome) g.result().payload(), leagueId);
            int[] life = g.shownLife();
            games.save(new DuelLeagueGame(leagueId, g.stage(), g.round(), g.table(), a.getId(), b.getId(), m.getId(),
                    in.get(g.winnerPlayer()).getId(), life[0], life[1], now));
        }
        for (DuelLeaguePlan.Standing s : o.standings()) {
            in.get(s.player()).result(s.wins(), s.losses(), s.byes(), s.diff(), s.swissRank(), s.seed(), o.rankOf(s.player()));
        }
        l.prize(in.get(o.ranking()[0]).getId(), prizeInk, prizeRedInk);
        l.finish(now);
        log.info("대회 끝 - league: {}, {}명, {}판", leagueId, n, o.games().stream().filter(g -> !g.bye()).count());
    }

    public Optional<LeagueResult> result(long leagueId, Long userId) {
        return tx.execute(s -> resultTx(leagueId, userId));
    }

    private Optional<LeagueResult> resultTx(long leagueId, Long userId) {
        DuelLeague l = leagues.findById(leagueId).orElse(null);
        if (l == null) return Optional.empty();
        LeagueFormat format = l.getFormat() == null ? null : new LeagueFormat(l.getFormat(), l.getSwissRounds(), l.getCut());
        boolean done = DuelLeague.DONE.equals(l.getStatus());
        List<DuelLeagueEntry> list = entries.findByLeagueIdOrderByIdAsc(leagueId);
        Integer me = null;
        Map<Long, Integer> noOf = new HashMap<>();
        Map<Long, String> nick = new HashMap<>();
        for (User u : users.findAllById(list.stream().map(DuelLeagueEntry::getUserId).toList())) nick.put(u.getId(), u.getNickname());
        List<LeaguePlayer> players = new ArrayList<>();
        Long myEntry = null;
        for (DuelLeagueEntry e : list) {
            if (e.getEntryNo() == null) continue;
            noOf.put(e.getId(), e.getEntryNo());
            boolean mine = e.getUserId().equals(userId);
            if (mine) { me = e.getEntryNo(); myEntry = e.getId(); }
            if (!done) continue;
            DuelInput in = DuelMatchBook.read(e.getSnapshot());
            players.add(new LeaguePlayer(e.getEntryNo(), nick.get(e.getUserId()), in == null ? null : in.name(), in == null ? null : in.grown(),
                    e.getFinalRank(), nz(e.getWins()), nz(e.getLosses()), nz(e.getByes()), nz(e.getDiff()), nz(e.getSwissRank()), nz(e.getFinalSeed()), mine));
        }
        players.sort(Comparator.comparing((LeaguePlayer p) -> p.rank() == null ? Integer.MAX_VALUE : p.rank()).thenComparingInt(LeaguePlayer::no));
        List<LeagueGameView> gameViews = new ArrayList<>();
        List<Long> myMatches = new ArrayList<>();
        if (done) {
            for (DuelLeagueGame g : games.findByLeagueIdOrderByIdAsc(leagueId)) {
                gameViews.add(new LeagueGameView(g.getStage(), g.getRoundNo(), g.getTableNo(), noOf.get(g.getAEntryId()),
                        g.getBEntryId() == null ? null : noOf.get(g.getBEntryId()), noOf.get(g.getWinnerEntryId()), g.getMatchId(),
                        g.getLifeA() == null ? null : new int[]{g.getLifeA(), g.getLifeB()}));
                if (myEntry != null && g.getMatchId() != null && (myEntry.equals(g.getAEntryId()) || myEntry.equals(g.getBEntryId()))) myMatches.add(g.getMatchId());
            }
        }
        return Optional.of(new LeagueResult(l.getId(), l.getLeagueDay(), l.getRoundNo(), l.getStatus(), l.getReason(), l.getStartedAt(), l.getFinishedAt(),
                format, l.getEntrants(), me, players, gameViews, myMatches, l.getPrizeState() == null ? null : prizeView(l, noOf.get(l.getPrizeEntryId()))));
    }

    private static LeaguePrize prizeView(DuelLeague l, Integer winnerNo) {
        return new LeaguePrize(winnerNo, nz(l.getPrizeInk()), nz(l.getPrizeRedInk()), l.getPrizeState());
    }

    private static int nz(Integer v) {
        return v == null ? 0 : v;
    }
}
