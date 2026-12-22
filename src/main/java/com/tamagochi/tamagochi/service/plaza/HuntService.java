package com.tamagochi.tamagochi.service.plaza;

import com.tamagochi.tamagochi.domain.farm.FarmCatalog;
import com.tamagochi.tamagochi.domain.spar.SparDrop;
import com.tamagochi.tamagochi.domain.tamagotchi.TrainBlock;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.repository.user.UserRepository;
import com.tamagochi.tamagochi.service.farm.FarmService;
import com.tamagochi.tamagochi.service.membership.PainterMembershipService;
import com.tamagochi.tamagochi.service.plaza.PlazaService.HuntResult;
import com.tamagochi.tamagochi.service.spar.SparDropService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class HuntService {
    static final double DROP_CHANCE = 0.015;

    private final UserRepository userRepository;
    private final TamagotchiRepository tamagotchiRepository;
    private final com.tamagochi.tamagochi.service.point.InkPouchService inkPouchService;
    private final SparDropService sparDropService;
    private final FarmService farmService;
    private final PainterMembershipService membershipService;
    private final com.tamagochi.tamagochi.service.usage.UsageRecorder usageRecorder;
    private final com.tamagochi.tamagochi.service.tamagotchi.PetFormRecorder petFormRecorder;
    private final com.tamagochi.tamagochi.service.tamagotchi.PetGrowRecorder petGrowRecorder;
    private final com.tamagochi.tamagochi.service.economy.DailyPlayService dailyPlayService;
    private final com.tamagochi.tamagochi.domain.economy.EconomyRules rules;
    private final com.tamagochi.tamagochi.service.tamagotchi.EvolutionInk evolutionInk;
    private final com.tamagochi.tamagochi.service.sticker.StickerHuntHook stickerHuntHook;

    public static String status(Tamagotchi t) {
        TrainBlock block = TrainBlock.of(t);
        return block == null ? null : block.why();
    }

    @Transactional
    public HuntResult hunt(long userId, String enemyKey, boolean questTick) {
        User user = userRepository.findById(userId).orElseThrow(() -> new IllegalStateException("유저가 없어요."));
        Tamagotchi t = tamagotchiRepository.findActiveByUserId(userId)
                .orElseThrow(() -> new IllegalStateException("다마고치가 존재하지 않습니다."));
        String blocked = status(t);
        if (blocked != null) {
            return new HuntResult(false, blocked, 0, 0, t.level(), t.getEvolutionStage().name(), false, null, 100 - t.getHunger(), t.getStrength());
        }

        boolean painter = membershipService.isPainter(userId);
        int levelBefore = t.level();
        com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage stageBefore = t.getEvolutionStage();
        int n = 0;
        if (rules.huntLightOn() && dailyPlayService.inlineReady()) n = dailyPlayService.addHunt(userId);
        else dailyPlayService.addHuntLater(userId);
        evolutionInk.gate(user, t);
        int exp = t.hunt(rules.huntCost(n, Tamagotchi.HUNT_COST));
        if (painter) {
            t.addExp(exp);
            exp *= 2;
        }
        evolutionInk.grown(t);
        usageRecorder.stageChanged(userId, t, stageBefore);
        petFormRecorder.record(userId, t);
        petGrowRecorder.hunted(userId, t);
        com.tamagochi.tamagochi.service.point.InkPouchService.Fill fill = inkPouchService.fill(userId, rules.huntPouchInk(n, painter));
        int ink = fill.added();
        if (questTick) farmService.progress(user, FarmCatalog.Quest.TRAIN, 1);
        SparDrop drop = sparDropService.roll(user, enemyKey, DROP_CHANCE);
        com.tamagochi.tamagochi.domain.sticker.StickerHuntDrop sticker = stickerHuntHook.pick(userId, enemyKey);

        log.info("광장 사냥 - user: {}, enemy: {}, n: {}, exp: {}, ink: {}, pouch: {}, level: {}", userId, enemyKey, n, exp, ink, fill.amount(), t.level());
        return new HuntResult(true, status(t), exp, ink, t.level(), t.getEvolutionStage().name(), t.level() > levelBefore,
                drop, 100 - t.getHunger(), t.getStrength(), sticker, new PlazaService.Pouch(fill.amount(), fill.cap(), fill.full()));
    }
}
