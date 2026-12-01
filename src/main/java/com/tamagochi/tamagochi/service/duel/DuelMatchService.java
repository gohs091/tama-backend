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

/**
 * 서버 판정 (카드 듀얼 한 판). 광장 1대1(친선)과 매일 대회가 DuelMatchBook 을 거쳐 부른다.
 * ① {@link #entrant(User)} 한 사람의 지금 끄적이 + 저장한 가방 · 작전을 판정 값으로 (아무것도 쓰지 않는다)
 * ② {@link #play(Entrant, Entrant, int)} 두 사람으로 한 판을 끝까지 계산한다 (DB 를 보지 않는 순수 계산. 같은 입력 · 같은 판 번호면 같은 결과)
 * 판정은 프론트 판정 40판(딱지를 번갈아 켬)과 같다 (domain/duel/engine, 기대값 388판으로 맞춤). 두뇌는 상대 가방을 모른다 (이 듀얼에서 드러난 스티커와 이번 턴 판 위에 켠 것만 본다).
 * 폰에 보낼 때 상대 가방을 가리는 일과 판 기록(입력 · 판 번호 · 규칙 판)을 남기는 일은 부르는 쪽이 한다.
 * tamagotchi.duel.enabled 가 true 일 때만 만들어진다.
 */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tamagotchi.duel.enabled", havingValue = "true")
public class DuelMatchService {

    private final DuelProfileService profileService;
    private final DuelBagRepository bagRepository;
    private final TamagotchiRepository tamagotchiRepository;

    /**
     * 한 사람의 판정 입력. ready 가 false 면 why: NO_PET · EGG (끄적이) · BAG_NOT_READY (주머니 다섯이 다 차지 않았거나 판정이 모르는 · 몸에 안 맞는 · 두 번 든 스티커)
     * player 는 ready 일 때만 있다. name 은 끄적이 이름 (화면용)
     */
    public record Entrant(Long userId, String petId, String name, Integer grown, boolean ready, String why, JudgePlayer player) {}

    /**
     * 한 판의 결과. match 는 화면이 받는 모양 그대로(두 쪽 가방이 다 들어 있다 — 폰에는 가려서 보낸다),
     * winner 0 = a · 1 = b, rule 은 판정 규칙 판 (기록에 싣는다)
     */
    public record Outcome(int seed, String rule, int winner, int turns, int[] life, DuelMatchView.Match match) {}

    /** 한 사람의 지금 끄적이 + 저장한 가방 · 작전 → 판정 입력. 아무것도 쓰지 않는다 */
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

    /** 작전: 판정이 아는 것만 (모르는 작전 · 없음은 힘껏) */
    static String planOf(String planId) {
        return planId != null && DuelRules.PLAN_NAMES.contains(planId) ? planId : "allin";
    }

    private String petName(User user, Profile profile) {
        if (profile.pet() == null) return null;
        return tamagotchiRepository.findActiveByUserId(user.getId()).map(Tamagotchi::getName).orElse(Tamagotchi.DEFAULT_NAME);
    }

    /** 새 판 번호 (판마다 새로 뽑는다. 프론트 newDuelSeed 와 같은 범위 1 ~ 10억) */
    public static int newSeed() {
        return 1 + ThreadLocalRandom.current().nextInt(1_000_000_000);
    }

    /** 두 사람으로 한 판 (a 가 앞자리). 둘 다 ready 여야 한다 */
    public Outcome play(Entrant a, Entrant b, int seed) {
        if (!a.ready() || !b.ready()) throw new IllegalArgumentException("겨루기에 나갈 수 없는 쪽이 있다");
        return play(a.player(), b.player(), face(a.name()), face(b.name()), seed);
    }

    /** 판정 값 둘로 한 판 (상대 저장본 · 스파링 상대 자리에도 쓴다). DB 를 보지 않는다 */
    public static Outcome play(JudgePlayer a, JudgePlayer b, DuelMatchView.Face fa, DuelMatchView.Face fb, int seed) {
        DuelMatchView.Match m = DuelJudge.judgeDuel("duel-" + seed, a, b, fa, fb, seed, DuelBrain.BRAIN, DuelBrain.BRAIN);
        return new Outcome(seed, DuelRules.RULE_VERSION, m.result().winner(), m.result().turns(), m.result().life(), m);
    }

    /** 한 판의 결과와 b 가 받는 모양 (outcome.match 는 a 가 받는 모양. 둘 다 가방은 아직 안 가렸다: DuelMatchMask) */
    public record Both(Outcome outcome, DuelMatchView.Match forB) {}

    /** 한 판을 한 번만 판정하고 두 사람이 받는 모양을 둘 다 만든다 (outcome 은 {@link #play(JudgePlayer, JudgePlayer, DuelMatchView.Face, DuelMatchView.Face, int)} 와 같다) */
    public static Both playBoth(JudgePlayer a, JudgePlayer b, DuelMatchView.Face fa, DuelMatchView.Face fb, int seed) {
        DuelMatchView.Match[] v = DuelJudge.judgeDuelBoth("duel-" + seed, a, b, fa, fb, seed, DuelBrain.BRAIN, DuelBrain.BRAIN);
        DuelMatchView.Match m = v[0];
        return new Both(new Outcome(seed, DuelRules.RULE_VERSION, m.result().winner(), m.result().turns(), m.result().life(), m), v[1]);
    }

    /** 그림 없는 겉모습 (그림은 부르는 쪽이 채운다) */
    public static DuelMatchView.Face face(String name) {
        DuelMatchView.Look none = DuelMatchView.Look.EMPTY;
        return new DuelMatchView.Face(name == null ? "" : name, List.of(none, none, none));
    }
}
