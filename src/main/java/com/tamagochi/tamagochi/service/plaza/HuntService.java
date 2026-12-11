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

/**
 * 광장 3D 방에서 몬스터 한 마리를 잡은 사람에게 주는 몫. 피로 1, 경험치 2(진화 가능 구간 1, 지저분하면 절반), 잉크 조각 확률 1.5%.
 * 검은 잉크는 지갑에 바로 주지 않고 잉크 주머니(InkPouchService)에 pouch-per-kill 씩 넣는다 (2026-12-12). 주머니가 가득 차면
 * 사냥은 그대로 되고(경험치 · 덤 · 포만감) 잉크만 더 들어가지 않는다 — 홈에서 정산하면 다시 쌓인다.
 * 포만감 · 파워는 하루 칸(daily_play)의 "오늘 몇 마리째"와 설정(economy.hunt.*, EconomyRules)으로 정한다:
 * 하루 light-kills-per-day 마리까지는 가벼운 사냥(포만감 · 파워는 drain-every 마리에 1씩), 그 뒤는 예전 규칙(매 마리 1씩).
 * 화가 회원은 경험치 2배, 주머니에 넣는 잉크도 2배(예전 규칙 구간에서는 늘, 가벼운 사냥에서는 하루 painter-double-kills-per-day 마리까지, -1이면 모든 마리).
 * 레벨 업 · 진화 구간 · 때 넘긴 자동 진화는 Tamagotchi.addExp 가 스파링과 똑같이 처리한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HuntService {

    /** 한 마리가 잉크 조각을 떨어뜨릴 확률 (스파링은 이긴 판에 15%) */
    static final double DROP_CHANCE = 0.015;

    private final UserRepository userRepository;
    private final TamagotchiRepository tamagotchiRepository;
    private final com.tamagochi.tamagochi.service.point.InkPouchService inkPouchService; // 사냥 잉크는 주머니로 (홈에서 정산)
    private final SparDropService sparDropService;
    private final FarmService farmService;
    private final PainterMembershipService membershipService;
    private final com.tamagochi.tamagochi.service.usage.UsageRecorder usageRecorder;
    private final com.tamagochi.tamagochi.service.tamagotchi.PetFormRecorder petFormRecorder; // 모습 기록 (pet_form)
    private final com.tamagochi.tamagochi.service.tamagotchi.PetGrowRecorder petGrowRecorder; // 키운 방향 기록: 잡은 마리 수 (pet_grow_day)
    private final com.tamagochi.tamagochi.service.economy.DailyPlayService dailyPlayService; // 하루 칸: 오늘 몇 마리째 (daily_play)
    private final com.tamagochi.tamagochi.domain.economy.EconomyRules rules; // 잉크 · 포만감의 숫자 (economy.hunt.*)
    private final com.tamagochi.tamagochi.service.tamagotchi.EvolutionInk evolutionInk; // 구간 끝을 넘겨 저절로 진화하면 검은 잉크 (모자라면 레벨이 멈춘다)
    private final com.tamagochi.tamagochi.service.sticker.StickerHuntHook stickerHuntHook; // 스티커 덤: 아주 드물게 봉지 쿠폰 · 스티커 (꺼져 있으면 아무것도 안 함)

    /** 사냥할 수 있으면 null, 아니면 이유(dead/away/asleep/egg/hungry/weak). 조건은 스파링과 같다(TrainBlock) */
    public static String status(Tamagotchi t) {
        TrainBlock block = TrainBlock.of(t);
        return block == null ? null : block.why();
    }

    /**
     * 한 마리 몫을 준다. 못 하는 상태면 아무것도 바꾸지 않고 ok=false 로 돌려준다.
     * ok 는 "이번 것을 받았는가"이고, 이번 것으로 다음부터 못 하게 되면 ok=true 에 why 를 채운다.
     */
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
        // 오늘 몇 마리째(1부터). 가벼운 사냥이 켜져 있으면 상한이 읽으니 같은 트랜잭션에서, 끄적이 · 지갑을 고치기 전에 센다 (잠금 순서).
        // 꺼져 있으면(기본) 숫자에 안 쓰이니 커밋 뒤에 따로 센다: 세기가 실패해도 사냥은 예전 규칙으로 끝난다 (n = 0).
        // 하루 칸 점검을 통과하지 못한 서버도 꺼진 쪽으로 돈다 (DailyPlayService.inlineReady: 안전판)
        int n = 0;
        if (rules.huntLightOn() && dailyPlayService.inlineReady()) n = dailyPlayService.addHunt(userId);
        else dailyPlayService.addHuntLater(userId);
        evolutionInk.gate(user, t);
        int exp = t.hunt(rules.huntCost(n, Tamagotchi.HUNT_COST));
        if (painter) {   // 화가 회원: 경험치 2배
            t.addExp(exp);
            exp *= 2;
        }
        evolutionInk.grown(t);
        usageRecorder.stageChanged(userId, t, stageBefore);   // 사냥 경험치로 구간 끝을 넘겨 저절로 진화했으면 사건 기록에 남긴다
        petFormRecorder.record(userId, t);
        petGrowRecorder.hunted(userId, t);
        com.tamagochi.tamagochi.service.point.InkPouchService.Fill fill = inkPouchService.fill(userId, rules.huntPouchInk(n, painter));   // 지갑이 아니라 주머니로
        int ink = fill.added();
        if (questTick) farmService.progress(user, FarmCatalog.Quest.TRAIN, 1);
        SparDrop drop = sparDropService.roll(user, enemyKey, DROP_CHANCE);
        com.tamagochi.tamagochi.domain.sticker.StickerHuntDrop sticker = stickerHuntHook.pick(userId, enemyKey);   // 스티커 덤: 새 트랜잭션 · 예외 없음

        log.info("광장 사냥 - user: {}, enemy: {}, n: {}, exp: {}, ink: {}, pouch: {}, level: {}", userId, enemyKey, n, exp, ink, fill.amount(), t.level());
        return new HuntResult(true, status(t), exp, ink, t.level(), t.getEvolutionStage().name(), t.level() > levelBefore,
                drop, 100 - t.getHunger(), t.getStrength(), sticker, new PlazaService.Pouch(fill.amount(), fill.cap(), fill.full()));
    }
}
