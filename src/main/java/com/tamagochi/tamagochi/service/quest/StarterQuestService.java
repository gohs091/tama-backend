package com.tamagochi.tamagochi.service.quest;

import com.tamagochi.tamagochi.domain.farm.Farm;
import com.tamagochi.tamagochi.domain.farm.FarmCatalog;
import com.tamagochi.tamagochi.domain.farm.FarmPlot;
import com.tamagochi.tamagochi.domain.quest.StarterQuest;
import com.tamagochi.tamagochi.domain.quest.StarterQuestProgress;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.domain.yard.YardCatalog;
import com.tamagochi.tamagochi.repository.battle.MeetBattleRepository;
import com.tamagochi.tamagochi.repository.farm.FarmRepository;
import com.tamagochi.tamagochi.repository.quest.StarterQuestProgressRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.repository.yard.YardRepository;
import com.tamagochi.tamagochi.service.point.PointService;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

@Service
@RequiredArgsConstructor
@Slf4j
public class StarterQuestService {
    public static final boolean RETRO_REWARD = false;

    private final StarterQuestProgressRepository progressRepository;
    private final TamagotchiRepository tamagotchiRepository;
    private final FarmRepository farmRepository;
    private final YardRepository yardRepository;
    private final MeetBattleRepository meetBattleRepository;
    private final PointService pointService;
    private final Clock clock;

    private boolean retroReward = RETRO_REWARD;

    void setRetroReward(boolean retroReward) {
        this.retroReward = retroReward;
    }

    public record QuestView(String id, int order, boolean done, boolean claimed, boolean claimable, int reward, boolean clientReported) {}

    public record View(List<QuestView> quests, int doneCount, int total, int balance, int granted) {}

    @Transactional
    public View get(User user) {
        return view(user, 0);
    }

    @Transactional
    public View claim(User user, String questId) {
        StarterQuest quest = StarterQuest.of(questId);
        if (progressRepository.claim(user.getId(), quest.id, clock.instant()) == 0) {
            boolean claimed = progressRepository.findByUserIdAndQuest(user.getId(), quest.id)
                    .map(StarterQuestProgress::isClaimed).orElse(false);
            throw new IllegalStateException(claimed ? "이미 받은 보상이에요." : "아직 끝내지 않은 퀘스트예요.");
        }
        pointService.earnPoint(user, quest.reward, "starter-quest-" + user.getId() + "-" + quest.id);
        log.info("첫걸음 보상 - user={}, quest={}, 잉크 {}", user.getId(), quest.id, quest.reward);
        return view(user, quest.reward);
    }

    @Transactional
    public View reportDone(User user, String questId) {
        StarterQuest quest = StarterQuest.of(questId);
        if (!quest.clientReported) throw new IllegalArgumentException("앱에서 알릴 수 없는 퀘스트예요.");
        record(user.getId(), quest);
        return view(user, 0);
    }

    public void markDone(User user, StarterQuest quest) {
        if (user != null) markDone(user.getId(), quest);
    }

    public void markDone(Long userId, StarterQuest quest) {
        if (userId == null || quest == null) return;
        try {
            record(userId, quest);
        } catch (RuntimeException e) {
            log.warn("첫걸음 기록 실패 - user={}, quest={}", userId, quest.id, e);
        }
    }

    private void record(Long userId, StarterQuest quest) {
        if (progressRepository.countDone(userId, quest.id) > 0) return;
        Instant now = clock.instant();
        if (progressRepository.markDone(userId, quest.id, now) > 0) return;
        if (progressRepository.insertDone(userId, quest.id, now) == 0) progressRepository.markDone(userId, quest.id, now);
    }

    private List<StarterQuestProgress> fill(Long userId) {
        List<StarterQuestProgress> rows = progressRepository.findByUserId(userId);
        Set<String> have = rows.stream().map(StarterQuestProgress::getQuest).collect(Collectors.toSet());
        List<StarterQuest> missing = Arrays.stream(StarterQuest.values()).filter(q -> !have.contains(q.id)).toList();
        if (missing.isEmpty()) return rows;

        Set<StarterQuest> proven = alreadyDone(userId);
        Instant now = clock.instant();
        for (StarterQuest q : missing) {
            if (!proven.contains(q)) progressRepository.insertOpen(userId, q.id);
            else if (retroReward) progressRepository.insertDone(userId, q.id, now);
            else progressRepository.insertBackfilled(userId, q.id, now);
        }
        if (!proven.isEmpty()) log.info("첫걸음 기존 유저 채우기 - user={}, 이미 한 항목 {}", userId, proven);
        return progressRepository.findByUserId(userId);
    }

    private Set<StarterQuest> alreadyDone(Long userId) {
        Set<StarterQuest> out = EnumSet.noneOf(StarterQuest.class);
        tamagotchiRepository.findActiveByUserId(userId).ifPresent(pet -> {
            EvolutionStage stage = pet.getEvolutionStage();
            boolean evolved = stage == EvolutionStage.CHILD || stage == EvolutionStage.ADULT;
            if (pet.getFeedCount() > 0) out.add(StarterQuest.CARE);
            if (stage != EvolutionStage.EGG && (pet.level() >= 2 || pet.wins() + pet.losses() > 0 || evolved)) out.add(StarterQuest.TRAIN);
            if (evolved) out.add(StarterQuest.EVOLVE);
            if (pet.getSleptAt() != null) out.add(StarterQuest.SLEEP);
            if (pet.battleWins() + pet.battleLosses() > 0) out.add(StarterQuest.MEET);
        });
        if (!out.contains(StarterQuest.MEET) && meetBattleRepository.countBattles(userId, LocalDateTime.of(2000, 1, 1, 0, 0)) > 0) {
            out.add(StarterQuest.MEET);
        }
        if (farmRepository.findByUserId(userId).map(StarterQuestService::everPlanted).orElse(false)) out.add(StarterQuest.FARM);
        if (yardRepository.findByUserId(userId)
                .map(yard -> yard.getSlots().keySet().stream().anyMatch(YardCatalog.ROOM_SLOTS::containsKey)).orElse(false)) {
            out.add(StarterQuest.ROOM);
        }
        return out;
    }

    private static boolean everPlanted(Farm farm) {
        return IntStream.range(0, FarmCatalog.PLOTS).mapToObj(farm::plot)
                .anyMatch((FarmPlot p) -> p.getCrop() != null || p.getSeq() > 0);
    }

    private View view(User user, int granted) {
        Map<String, StarterQuestProgress> rows = fill(user.getId()).stream()
                .collect(Collectors.toMap(StarterQuestProgress::getQuest, Function.identity(), (a, b) -> a));
        List<QuestView> quests = Arrays.stream(StarterQuest.values()).map(q -> {
            StarterQuestProgress p = rows.get(q.id);
            boolean done = p != null && p.isDone();
            boolean claimed = p != null && p.isClaimed();
            return new QuestView(q.id, q.order(), done, claimed, done && !claimed,
                    p != null && p.isBackfilled() ? 0 : q.reward, q.clientReported);
        }).toList();
        return new View(quests, (int) quests.stream().filter(QuestView::done).count(), quests.size(),
                pointService.getWallet(user).getBalance(), granted);
    }
}
