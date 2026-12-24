package com.tamagochi.tamagochi.service.duel;

import com.tamagochi.tamagochi.domain.duel.DuelLeague;
import com.tamagochi.tamagochi.domain.duel.DuelLeagueEntry;
import com.tamagochi.tamagochi.domain.duel.DuelLeagueGame;
import com.tamagochi.tamagochi.repository.duel.DuelLeagueEntryRepository;
import com.tamagochi.tamagochi.repository.duel.DuelLeagueGameRepository;
import com.tamagochi.tamagochi.repository.duel.DuelLeagueRepository;
import com.tamagochi.tamagochi.repository.duel.DuelMatchRepository;
import com.tamagochi.tamagochi.service.duel.DuelLeagueViews.FinalOf;
import com.tamagochi.tamagochi.service.duel.DuelLeagueViews.PublicFinal;
import com.tamagochi.tamagochi.service.duel.DuelViews.MatchView;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@ConditionalOnExpression("${tamagotchi.duel.enabled:false} and ${tamagotchi.duel.league-enabled:false} and ${tamagotchi.duel.public-final-enabled:true}")
public class DuelPublicFinalService {

    public static final Duration TTL = Duration.ofSeconds(60);

    private final DuelLeagueRepository leagues;
    private final DuelLeagueEntryRepository entries;
    private final DuelLeagueGameRepository games;
    private final DuelMatchRepository matches;
    private final DuelMatchBook book;

    private record Memo(long at, Optional<PublicFinal> value) {}

    private volatile Memo memo;

    public Optional<PublicFinal> latest() {
        Memo m = memo;
        long now = System.nanoTime();
        if (m != null && now - m.at() < TTL.toNanos()) return m.value();
        Optional<PublicFinal> v = leagues.findFirstByStatusOrderByFinishedAtDescIdDesc(DuelLeague.DONE).flatMap(this::finalOf);
        memo = new Memo(now, v);
        return v;
    }

    void forget() {
        memo = null;
    }

    Optional<PublicFinal> finalOf(DuelLeague l) {
        if (!DuelLeague.DONE.equals(l.getStatus())) return Optional.empty();
        DuelLeagueGame g = finalGame(l.getId());
        if (g == null) return Optional.empty();
        Integer you = matches.findById(g.getMatchId()).map(r -> r.getWinner()).orElse(null);
        if (you == null) return Optional.empty();
        return book.spectate(g.getMatchId(), you).map(s -> {
            MatchView v = s.view();
            return new PublicFinal(v.matchId(), v.kind(), v.you(), v.rule(), v.createdAt(), v.foe(), v.won(), v.result(), v.replayable(), v.match(),
                    s.player(), new FinalOf(l.getId(), l.getLeagueDay(), l.getRoundNo(), l.getEntrants(), l.getFormat(), g.getStage(), l.getFinishedAt()));
        });
    }

    private DuelLeagueGame finalGame(Long leagueId) {
        List<DuelLeagueGame> played = games.findByLeagueIdOrderByIdAsc(leagueId).stream().filter(g -> g.getMatchId() != null).toList();
        Optional<DuelLeagueGame> last = played.stream().filter(g -> DuelLeaguePlan.STAGE_FINAL.equals(g.getStage()))
                .max(Comparator.comparing(DuelLeagueGame::getRoundNo).thenComparing(DuelLeagueGame::getTableNo).thenComparing(DuelLeagueGame::getId));
        if (last.isPresent()) return last.get();
        Long first = null, second = null;
        for (DuelLeagueEntry e : entries.findByLeagueIdOrderByIdAsc(leagueId)) {
            if (Objects.equals(e.getFinalRank(), 1)) first = e.getId();
            else if (Objects.equals(e.getFinalRank(), 2)) second = e.getId();
        }
        if (first == null || second == null) return null;
        for (int k = played.size() - 1; k >= 0; k--) {
            DuelLeagueGame g = played.get(k);
            if ((first.equals(g.getAEntryId()) && second.equals(g.getBEntryId())) || (second.equals(g.getAEntryId()) && first.equals(g.getBEntryId()))) return g;
        }
        return null;
    }
}
