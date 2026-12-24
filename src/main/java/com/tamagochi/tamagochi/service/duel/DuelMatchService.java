package com.tamagochi.tamagochi.service.duel;

import com.tamagochi.tamagochi.domain.duel.DuelBag;
import com.tamagochi.tamagochi.domain.duel.engine.DuelBrain;
import com.tamagochi.tamagochi.domain.duel.engine.DuelInkTable;
import com.tamagochi.tamagochi.domain.duel.engine.DuelJudge;
import com.tamagochi.tamagochi.domain.duel.engine.DuelMatchView;
import com.tamagochi.tamagochi.domain.duel.engine.DuelRules;
import com.tamagochi.tamagochi.domain.duel.engine.JudgePlayer;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.duel.DuelBagRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.service.duel.DuelViews.Profile;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tamagotchi.duel.enabled", havingValue = "true")
public class DuelMatchService {

    private final DuelProfileService profileService;
    private final DuelBagRepository bagRepository;
    private final TamagotchiRepository tamagotchiRepository;

    public record Entrant(Long userId, String petId, String name, Integer grown, boolean ready, String why, JudgePlayer player) {}

    public record Outcome(int seed, String rule, int winner, int turns, int[] life, DuelMatchView.Match match) {}

    @Transactional(readOnly = true)
    public Entrant entrant(User user) {
        Profile profile = profileService.profile(user);
        String petId = profile.pet() == null ? null : profile.pet().id();
        String name = petName(user, profile);
        DuelFighters.Me me = DuelFighters.me(profile, DuelInkTable.get());
        if (me == null) return new Entrant(user.getId(), petId, name, null, false, profile.why() != null ? profile.why() : "EGG", null);
        DuelBag bag = petId == null ? null : bagRepository.findByPetPublicId(petId).orElse(null);
        List<String> deck = bag == null ? null : DuelFighters.readyDeck(bag.pockets(), me.player().body());
        if (deck == null) return new Entrant(user.getId(), petId, name, me.grown(), false, "BAG_NOT_READY", null);
        return new Entrant(user.getId(), petId, name, me.grown(), true, null, me.with(deck, planOf(bag.getPlanId())));
    }

    static String planOf(String planId) {
        return planId != null && DuelRules.PLAN_NAMES.contains(planId) ? planId : "allin";
    }

    private String petName(User user, Profile profile) {
        if (profile.pet() == null) return null;
        return tamagotchiRepository.findActiveByUserId(user.getId()).map(Tamagotchi::getName).orElse(Tamagotchi.DEFAULT_NAME);
    }

    public static int newSeed() {
        return 1 + ThreadLocalRandom.current().nextInt(1_000_000_000);
    }

    public Outcome play(Entrant a, Entrant b, int seed) {
        if (!a.ready() || !b.ready()) throw new IllegalArgumentException("겨루기에 나갈 수 없는 쪽이 있다");
        return play(a.player(), b.player(), face(a.name()), face(b.name()), seed);
    }

    public static Outcome play(JudgePlayer a, JudgePlayer b, DuelMatchView.Face fa, DuelMatchView.Face fb, int seed) {
        DuelMatchView.Match m = DuelJudge.judgeDuel("duel-" + seed, a, b, fa, fb, seed, DuelBrain.BRAIN, DuelBrain.BRAIN);
        return new Outcome(seed, DuelRules.RULE_VERSION, m.result().winner(), m.result().turns(), m.result().life(), m);
    }

    public record Both(Outcome outcome, DuelMatchView.Match forB) {}

    public static Both playBoth(JudgePlayer a, JudgePlayer b, DuelMatchView.Face fa, DuelMatchView.Face fb, int seed) {
        DuelMatchView.Match[] v = DuelJudge.judgeDuelBoth("duel-" + seed, a, b, fa, fb, seed, DuelBrain.BRAIN, DuelBrain.BRAIN);
        DuelMatchView.Match m = v[0];
        return new Both(new Outcome(seed, DuelRules.RULE_VERSION, m.result().winner(), m.result().turns(), m.result().life(), m), v[1]);
    }

    public static DuelMatchView.Face face(String name) {
        DuelMatchView.Look none = DuelMatchView.Look.EMPTY;
        return new DuelMatchView.Face(name == null ? "" : name, List.of(none, none, none));
    }
}
