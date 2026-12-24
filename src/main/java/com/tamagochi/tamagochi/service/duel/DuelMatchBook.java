package com.tamagochi.tamagochi.service.duel;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamagochi.tamagochi.domain.duel.DuelMatch;
import com.tamagochi.tamagochi.domain.duel.engine.DuelMatchView;
import com.tamagochi.tamagochi.domain.duel.engine.DuelRules;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.duel.DuelMatchRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.repository.user.UserRepository;
import com.tamagochi.tamagochi.service.duel.DuelViews.Foe;
import com.tamagochi.tamagochi.service.duel.DuelViews.MatchResult;
import com.tamagochi.tamagochi.service.duel.DuelViews.MatchView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tamagotchi.duel.enabled", havingValue = "true")
public class DuelMatchBook {

    static final ObjectMapper JSON = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private final DuelMatchService matchService;
    private final DuelMatchRepository repository;
    private final TamagotchiRepository tamagotchiRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    public record Ready(DuelInput input, String need) {
        public boolean ok() {
            return input != null;
        }
    }

    public record Recorded(DuelMatch row, MatchView forA, MatchView forB) {}

    @Transactional(readOnly = true)
    public Ready ready(User user) {
        DuelMatchService.Entrant e = matchService.entrant(user);
        if (!e.ready()) return new Ready(null, e.why() != null ? e.why() : "BAG_NOT_READY");
        Tamagotchi pet = tamagotchiRepository.findActiveByUserId(user.getId()).orElse(null);
        List<DuelInput.LookKey> looks = pet == null ? null : List.of(
                new DuelInput.LookKey(pet.getBabyImageKey(), pet.getBabyFacing()),
                new DuelInput.LookKey(pet.getChildImageKey(), pet.getChildFacing()),
                new DuelInput.LookKey(pet.getAdultImageKey(), pet.getAdultFacing()));
        return new Ready(new DuelInput(e.petId(), e.name(), e.grown(), e.player(), looks), null);
    }

    @Transactional(readOnly = true)
    public Ready ready(Long userId) {
        User user = userId == null ? null : userRepository.findById(userId).orElse(null);
        return user == null ? new Ready(null, "NO_PET") : ready(user);
    }

    public static DuelMatchService.Both compute(DuelInput a, DuelInput b, int seed) {
        return DuelMatchService.playBoth(a.player(), b.player(), a.face(), b.face(), seed);
    }

    @Transactional
    public Recorded record(String kind, long aUserId, DuelInput a, long bUserId, DuelInput b, int seed, Long leagueId) {
        DuelMatchService.Both both = compute(a, b, seed);
        DuelMatch row = save(kind, aUserId, a, bUserId, b, both.outcome(), leagueId);
        return new Recorded(row, view(row, 0, both.outcome().match(), petName(b), nickname(bUserId)),
                view(row, 1, both.forB(), petName(a), nickname(aUserId)));
    }

    @Transactional
    public DuelMatch save(String kind, long aUserId, DuelInput a, long bUserId, DuelInput b, DuelMatchService.Outcome o, Long leagueId) {
        int[] life = o.life();
        return repository.save(new DuelMatch(kind, aUserId, bUserId, a.petId(), b.petId(), o.seed(), o.rule(), write(a), write(b),
                o.winner(), o.turns(), life[0], life[1], leagueId, LocalDateTime.now(clock)));
    }

    @Transactional(readOnly = true)
    public Optional<MatchView> view(long matchId, Long userId) {
        DuelMatch row = repository.findById(matchId).orElse(null);
        if (row == null) return Optional.empty();
        int you = row.sideOf(userId);
        if (you < 0) return Optional.empty();
        DuelInput a = read(row.getAInput()), b = read(row.getBInput());
        DuelInput foe = you == 0 ? b : a;
        String foeNick = nickname(you == 0 ? row.getBUserId() : row.getAUserId());
        DuelMatchView.Match match = replay(row, a, b, you);
        return Optional.of(view(row, you, match, foe == null ? null : foe.name(), foeNick));
    }

    public record Spectated(MatchView view, Foe player) {}

    @Transactional(readOnly = true)
    public Optional<Spectated> spectate(long matchId, int you) {
        if (you != 0 && you != 1) return Optional.empty();
        DuelMatch row = repository.findById(matchId).orElse(null);
        if (row == null) return Optional.empty();
        DuelInput a = read(row.getAInput()), b = read(row.getBInput());
        DuelInput mine = you == 0 ? a : b, foe = you == 0 ? b : a;
        DuelMatchView.Match match = replay(row, a, b, you);
        DuelMatchView.Match shown = match == null ? null : DuelMatchMask.forSpectator(match);
        MatchView v = new MatchView(row.getId(), row.getKind(), you, row.getRuleVersion(), row.getCreatedAt(),
                new Foe(nickname(you == 0 ? row.getBUserId() : row.getAUserId()), petName(foe)),
                row.getWinner() == you, new MatchResult(row.getWinner(), row.getTurns(), new int[]{row.getLifeA(), row.getLifeB()}),
                shown != null, shown);
        return Optional.of(new Spectated(v, new Foe(nickname(you == 0 ? row.getAUserId() : row.getBUserId()), petName(mine))));
    }

    private static DuelMatchView.Match replay(DuelMatch row, DuelInput a, DuelInput b, int you) {
        if (!DuelRules.RULE_VERSION.equals(row.getRuleVersion()) || a == null || b == null) return null;
        try {
            DuelMatchService.Both both = compute(a, b, row.getSeed());
            DuelMatchService.Outcome o = both.outcome();
            if (o.winner() == row.getWinner() && o.turns() == row.getTurns() && o.life()[0] == row.getLifeA() && o.life()[1] == row.getLifeB()) {
                return you == 0 ? o.match() : both.forB();
            }
            log.warn("듀얼 판을 다시 계산하니 기록과 다름 (규칙 판을 올리지 않고 판정이 바뀜?) - match: {}", row.getId());
        } catch (RuntimeException e) {
            log.warn("듀얼 판을 다시 계산하지 못함 - match: {}", row.getId(), e);
        }
        return null;
    }

    private static MatchView view(DuelMatch row, int you, DuelMatchView.Match match, String foePet, String foeNick) {
        DuelMatchView.Match shown = match == null ? null : DuelMatchMask.forViewer(match, you);
        return new MatchView(row.getId(), row.getKind(), you, row.getRuleVersion(), row.getCreatedAt(), new Foe(foeNick, foePet),
                row.getWinner() == you, new MatchResult(row.getWinner(), row.getTurns(), new int[]{row.getLifeA(), row.getLifeB()}),
                shown != null, shown);
    }

    private static String petName(DuelInput in) {
        return in == null ? null : in.name();
    }

    private String nickname(Long userId) {
        return userId == null ? null : userRepository.findById(userId).map(User::getNickname).orElse(null);
    }

    static String write(DuelInput in) {
        try {
            return JSON.writeValueAsString(in);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("겨루기 저장본을 적지 못함", e);
        }
    }

    static DuelInput read(String json) {
        if (json == null) return null;
        try {
            return JSON.readValue(json, DuelInput.class);
        } catch (JsonProcessingException e) {
            log.warn("듀얼 저장본을 읽지 못함", e);
            return null;
        }
    }
}
