package com.tamagochi.tamagochi.service.battle;

import com.tamagochi.tamagochi.domain.battle.MeetBattle;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.repository.battle.MeetBattleRepository;
import com.tamagochi.tamagochi.repository.user.UserRepository;
import com.tamagochi.tamagochi.service.point.PointService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static com.tamagochi.tamagochi.service.battle.MeetBattleRules.*;

@Service
@RequiredArgsConstructor
public class MeetBattleRecorder {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final MeetBattleRepository battleRepository;
    private final UserRepository userRepository;
    private final PointService pointService;
    private final TamagotchiRepository tamagotchiRepository;
    private final com.tamagochi.tamagochi.service.farm.FarmService farmService;
    private final com.tamagochi.tamagochi.service.quest.StarterQuestService starterQuestService;

    public record Rewards(int host, int guest, boolean hostCharged, boolean guestCharged, int hostFreeLeft, int guestFreeLeft) {
        public Rewards(int host, int guest) { this(host, guest, false, false, 0, 0); }
    }

    @Transactional(readOnly = true)
    public String nickname(Long userId) {
        return userRepository.findById(userId).map(User::getNickname).map(String::strip).orElse("");
    }

    @Transactional(readOnly = true)
    public long battlesToday(Long userId) {
        return battleRepository.countBattles(userId, startOfTodayKst());
    }

    @Transactional(readOnly = true)
    public String blockReason(Long userId) {
        if (battlesToday(userId) < FREE_DAILY_BATTLES) return null;
        return tamagotchiRepository.findActiveByUserId(userId).map(p -> p.battleShortage(BATTLE_COST)).orElse(null);
    }

    static LocalDateTime startOfTodayKst() {
        return LocalDate.now(KST).atStartOfDay(KST).withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
    }

    @Transactional
    public Rewards record(Long hostId, Long guestId, int winner, Long quitter, int hostTaps, int guestTaps) {
        LocalDateTime since = startOfTodayKst();
        long hostBefore = battleRepository.countBattles(hostId, since);
        long guestBefore = battleRepository.countBattles(guestId, since);
        boolean pairOk = battleRepository.countPairRewarded(hostId, guestId, since) < PAIR_DAILY_REWARDED;
        boolean hostOk = pairOk && battleRepository.countRewarded(hostId, since) < DAILY_REWARDED;
        boolean guestOk = pairOk && battleRepository.countRewarded(guestId, since) < DAILY_REWARDED;

        Long winnerId = winner > 0 ? hostId : winner < 0 ? guestId : null;
        int hostReward = hostOk ? amount(hostId, winnerId, quitter) : 0;
        int guestReward = guestOk ? amount(guestId, winnerId, quitter) : 0;

        MeetBattle battle = battleRepository.save(MeetBattle.builder()
                .hostUserId(hostId).guestUserId(guestId).winnerUserId(winnerId)
                .hostTaps(hostTaps).guestTaps(guestTaps)
                .hostReward(hostReward).guestReward(guestReward)
                .quit(quitter != null)
                .build());
        if (!hostId.equals(quitter)) farmService.progress(hostId, com.tamagochi.tamagochi.domain.farm.FarmCatalog.Quest.BATTLE, 1);
        if (!guestId.equals(quitter)) farmService.progress(guestId, com.tamagochi.tamagochi.domain.farm.FarmCatalog.Quest.BATTLE, 1);
        starterQuestService.markDone(hostId, com.tamagochi.tamagochi.domain.quest.StarterQuest.MEET);
        starterQuestService.markDone(guestId, com.tamagochi.tamagochi.domain.quest.StarterQuest.MEET);
        grant(hostId, hostReward, battle.getId());
        grant(guestId, guestReward, battle.getId());
        int hostResult = quitter != null ? (quitter.equals(hostId) ? -1 : 1) : winner;
        boolean hostCharged = settle(hostId, hostResult, hostBefore);
        boolean guestCharged = settle(guestId, -hostResult, guestBefore);
        return new Rewards(hostReward, guestReward, hostCharged, guestCharged,
                (int) Math.max(0, FREE_DAILY_BATTLES - hostBefore - 1), (int) Math.max(0, FREE_DAILY_BATTLES - guestBefore - 1));
    }

    private boolean settle(Long userId, int result, long battlesBefore) {
        Tamagotchi pet = tamagotchiRepository.findActiveByUserId(userId).orElse(null);
        if (pet == null) return false;
        pet.recordBattle(result);
        if (battlesBefore < FREE_DAILY_BATTLES || pet.battleShortage(BATTLE_COST) != null) return false;
        pet.consumeForTraining(BATTLE_COST, BATTLE_COST);
        return true;
    }

    private static int amount(Long me, Long winnerId, Long quitter) {
        if (me.equals(quitter)) return 0;
        if (winnerId == null) return DRAW_INK;
        return me.equals(winnerId) ? WIN_INK : LOSE_INK;
    }

    private void grant(Long userId, int amount, Long battleId) {
        if (amount <= 0) return;
        User user = userRepository.findById(userId).orElse(null);
        if (user == null) return;
        pointService.earnPoint(user, amount, "meet-battle-" + battleId + "-" + userId);
    }

}
