package com.tamagochi.tamagochi.service.tower;

import com.tamagochi.tamagochi.domain.lunch.Pantry;
import com.tamagochi.tamagochi.domain.tamagotchi.EvolutionStage;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.tower.TowerFloorCatalog;
import com.tamagochi.tamagochi.domain.tower.TowerMonsterCatalog;
import com.tamagochi.tamagochi.domain.tower.TowerProgress;
import com.tamagochi.tamagochi.domain.tower.TowerRules;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.lunch.PantryRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.repository.tower.TowerProgressRepository;
import com.tamagochi.tamagochi.service.common.OptimisticRetry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@Slf4j
public class TowerService {
    public static final String SATIETY_EMPTY = "SATIETY_EMPTY";
    public static final String PET_UNAVAILABLE = "PET_UNAVAILABLE";
    public static final String RETURNED = "RETURNED";
    public static final String TIME_UP = "TIME_UP";
    public static final String TOP_FLOOR_CLEARED = "TOP_FLOOR_CLEARED";

    static {
        TowerFloorCatalog.floors();
        TowerMonsterCatalog.monsters();
    }

    private final TowerProgressRepository progressRepository;
    private final PantryRepository pantryRepository;
    private final TamagotchiRepository tamagotchiRepository;
    private final OptimisticRetry retry;
    private final Clock clock;
    private final int minMapSeconds;

    public TowerService(TowerProgressRepository progressRepository, PantryRepository pantryRepository,
                        TamagotchiRepository tamagotchiRepository, OptimisticRetry retry, Clock clock,
                        @Value("${tower.clear-map.min-seconds:20}") int minMapSeconds) {
        this.progressRepository = progressRepository;
        this.pantryRepository = pantryRepository;
        this.tamagotchiRepository = tamagotchiRepository;
        this.retry = retry;
        this.clock = clock;
        this.minMapSeconds = minMapSeconds;
    }

    public record Result(boolean mapCleared, int spentSatiety, boolean floorCleared, boolean firstClear,
                         boolean expeditionEnded, String endReason) {
        static final Result NONE = new Result(false, 0, false, false, false, null);

        static Result ended(String reason) {
            return new Result(false, 0, false, false, true, reason);
        }
    }

    public record View(int highestFloor, int maxDepartFloor, int currentFloor, int currentMap, int mapsPerFloor,
                       boolean onExpedition, int satiety, int spentToday, int mapSatietyCost, int bagCount, Result result,
                       int openFloorCap, Long expeditionSecondsLeft, String runId, Long secondsUntilClear,
                       String faction, Integer wheel, List<String> rescueNpcIds, MapMonstersView currentMapMonsters) {}

    public record MapMonstersView(int normal, int swarm, int boss, boolean provisional) {}

    private record Loaded(TowerProgress progress, boolean timedOut) {}

    public View get(User user) {
        return retry.run(() -> {
            Loaded loaded = load(user);
            return view(user, loaded.progress(), loaded.timedOut() ? Result.ended(TIME_UP) : Result.NONE);
        });
    }

    public int expireTimedOut() {
        int ended = 0;
        for (Long id : progressRepository.findIdsOnExpedition()) {
            try {
                boolean expired = retry.run(() -> progressRepository.findById(id)
                        .map(p -> p.expireIfTimedOut(LocalDateTime.now(clock))).orElse(false));
                if (expired) ended++;
            } catch (RuntimeException e) {
                log.warn("원정 만료 처리 실패 - progress={}", id, e);
            }
        }
        return ended;
    }

    public View depart(User user, Integer floor) {
        return retry.run(() -> {
            TowerProgress progress = load(user).progress();
            if (progress.isOnExpedition()) throw new CodedException("ON_EXPEDITION", "이미 탑에 가 있어요.");

            Tamagotchi pet = tamagotchiRepository.findActiveByUserId(user.getId())
                    .orElseThrow(() -> new CodedException("NO_PET", "끄적이가 없어요."));
            if (pet.isDead()) throw new CodedException("PET_UNAVAILABLE", "끄적이가 죽어서 탑에 갈 수 없어요.");
            if (pet.getEvolutionStage() == EvolutionStage.EGG) throw new CodedException("PET_UNAVAILABLE", "알이 깨어나면 탑에 갈 수 있어요.");
            if (pet.isSleeping()) throw new CodedException("PET_UNAVAILABLE", "자고 있을 땐 탑에 갈 수 없어요.");
            if (pet.isBathing()) throw new CodedException("PET_UNAVAILABLE", "잉크통에 들어가 있을 땐 탑에 갈 수 없어요.");
            if (pet.isAdventuring()) throw new CodedException("PET_UNAVAILABLE", "모험을 떠나 있을 땐 탑에 갈 수 없어요.");

            int target = floor == null ? progress.maxDepartFloor() : floor;
            if (target < TowerRules.FIRST_FLOOR || target > progress.maxDepartFloor()) {
                throw new CodedException("FLOOR_LOCKED", "아직 갈 수 없는 층이에요.");
            }
            if (pet.satiety() < TowerRules.MAP_SATIETY_COST && bagCount(user) == 0) {
                throw new CodedException("NOT_ENOUGH_SATIETY", "배가 고파서 탑에 갈 수 없어요.");
            }
            progress.depart(target, LocalDateTime.now(clock), UUID.randomUUID().toString());
            return view(user, progress, Result.NONE);
        });
    }

    public View clearMap(User user, String runId, Integer floor, Integer map) {
        return retry.run(() -> {
            Loaded loaded = load(user);
            TowerProgress progress = loaded.progress();
            if (loaded.timedOut()) return view(user, progress, Result.ended(TIME_UP));
            if (!progress.isOnExpedition()) throw new CodedException("NOT_ON_EXPEDITION", "탑에 가 있지 않아요.");
            if (runId != null && !runId.isBlank() && !runId.equals(progress.getRunId())) {
                throw new CodedException("RUN_MISMATCH", "지금 원정과 맞지 않아요. 탑 화면을 다시 열어 주세요.");
            }
            if (floor != null && map != null && progress.justCleared(floor, map)) {
                return view(user, progress, Result.NONE);
            }
            if ((floor != null && floor != progress.getCurrentFloor()) || (map != null && map != progress.getCurrentMap())) {
                throw new CodedException("MAP_MISMATCH", "지금 있는 맵과 맞지 않아요. 탑 화면을 다시 열어 주세요.");
            }

            Tamagotchi pet = tamagotchiRepository.findActiveByUserId(user.getId()).filter(p -> !p.isDead()).orElse(null);
            if (pet == null) {
                progress.endExpedition();
                return view(user, progress, Result.ended(PET_UNAVAILABLE));
            }
            if (pet.satiety() < TowerRules.MAP_SATIETY_COST) {
                if (bagCount(user) > 0) {
                    throw new CodedException("NOT_ENOUGH_SATIETY", "배가 고파요. 가방의 도시락을 먼저 먹어요.");
                }
                progress.endExpedition();
                return view(user, progress, Result.ended(SATIETY_EMPTY));
            }
            LocalDateTime now = LocalDateTime.now(clock);
            if (progress.secondsUntilClear(now, minMapSeconds) > 0) {
                throw new CodedException("MAP_TOO_SOON", "아직 이 맵을 다 돌지 못했어요.");
            }

            int spent = pet.spendSatiety(Math.min(TowerRules.MAP_SATIETY_COST, pet.satiety() - TowerRules.SATIETY_FLOOR));
            progress.addSpent(LocalDate.now(clock), spent);
            TowerProgress.Advance advance = progress.advance(now);

            String endReason = null;
            if (advance.topCleared()) {
                endReason = TOP_FLOOR_CLEARED;
            } else if (pet.satiety() < TowerRules.MAP_SATIETY_COST && bagCount(user) == 0) {
                progress.endExpedition();
                endReason = SATIETY_EMPTY;
            }
            return view(user, progress, new Result(true, spent, advance.floorCleared(), advance.firstClear(),
                    endReason != null, endReason));
        });
    }

    public View clearMap(User user) {
        return clearMap(user, null, null, null);
    }

    public View returnHome(User user) {
        return retry.run(() -> {
            Loaded loaded = load(user);
            TowerProgress progress = loaded.progress();
            if (loaded.timedOut()) return view(user, progress, Result.ended(TIME_UP));
            if (!progress.isOnExpedition()) return view(user, progress, Result.NONE);
            progress.endExpedition();
            return view(user, progress, Result.ended(RETURNED));
        });
    }

    private int bagCount(User user) {
        return pantryRepository.findByUserId(user.getId()).map(Pantry::bagUsed).orElse(0);
    }

    private Loaded load(User user) {
        TowerProgress progress = progressRepository.findByUserId(user.getId())
                .orElseGet(() -> progressRepository.save(new TowerProgress(user)));
        return new Loaded(progress, progress.expireIfTimedOut(LocalDateTime.now(clock)));
    }

    private View view(User user, TowerProgress progress, Result result) {
        int satiety = tamagotchiRepository.findActiveByUserId(user.getId()).map(Tamagotchi::satiety).orElse(0);
        LocalDateTime now = LocalDateTime.now(clock);
        TowerFloorCatalog.Floor floor = TowerFloorCatalog.floor(progress.getCurrentFloor()).orElse(null);
        MapMonstersView monsters = floor == null ? null : floor.map(progress.getCurrentMap())
                .map(m -> new MapMonstersView(m.normal(), m.swarm(), m.boss(), m.provisional())).orElse(null);
        return new View(progress.getHighestFloor(), progress.maxDepartFloor(), progress.getCurrentFloor(), progress.getCurrentMap(),
                TowerFloorCatalog.mapsPerFloor(progress.getCurrentFloor()), progress.isOnExpedition(), satiety,
                progress.spentToday(LocalDate.now(clock)), TowerRules.MAP_SATIETY_COST, bagCount(user), result,
                TowerFloorCatalog.openFloorCap(), progress.secondsLeft(now),
                progress.getRunId(), progress.secondsUntilClear(now, minMapSeconds),
                floor == null ? null : floor.faction(), floor == null ? null : floor.wheel(),
                floor == null ? List.of() : floor.rescueNpcIds(), monsters);
    }
}
