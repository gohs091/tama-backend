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

/**
 * 지난 결승 다시 보기 (final-replay-api-note.md): 가장 최근에 끝난(DONE) 매일 대회의 결승 한 판을 누구나 (로그인한 사람) 본다. 아무것도 쓰지 않는다.
 * - 결승 = 결선(FINAL)이 있으면 그 마지막 판 (2명 대회의 한 판 · 스위스 뒤 결선의 마지막 판), 없으면(3 ~ 4명 리그) 1위와 2위가 맞붙은 판
 * - 우승자 쪽 기준으로 다시 계산하고 두 쪽 가방을 다 가린다 ({@link DuelMatchBook#spectate})
 * - 열리지 않은(CANCELLED) · 실패한(FAILED) 대회는 건너뛴다. 끝난 대회가 하나도 없으면 빈 값 (API 는 404)
 * 모두에게 같은 답이라 {@link #TTL} 동안 기억해 둔다 (판을 다시 계산하는 값을 아끼려고. 새 대회가 끝나도 그만큼 늦게 보일 수 있다).
 * 듀얼 · 대회 · 이 기능 스위치(tamagotchi.duel.public-final-enabled, 기본 켬)가 모두 켜져 있을 때만 만들어진다 (아니면 404).
 */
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

    /** 가장 최근에 끝난 대회의 결승 (없으면 빈 값). TTL 동안은 기억해 둔 답 */
    public Optional<PublicFinal> latest() {
        Memo m = memo;
        long now = System.nanoTime();
        if (m != null && now - m.at() < TTL.toNanos()) return m.value();
        Optional<PublicFinal> v = leagues.findFirstByStatusOrderByFinishedAtDescIdDesc(DuelLeague.DONE).flatMap(this::finalOf);
        memo = new Memo(now, v);
        return v;
    }

    /** 테스트: 기억해 둔 답을 버린다 */
    void forget() {
        memo = null;
    }

    /** 이 대회의 결승 (끝나지 않았거나 결승 판이 없으면 빈 값) */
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

    /** 결선(FINAL)의 마지막 판, 결선이 없으면 1위와 2위가 맞붙은 판 (부전승은 판이 없어 빼고) */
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
