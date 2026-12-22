package com.tamagochi.tamagochi.service.lunch;

import com.tamagochi.tamagochi.domain.lunch.LunchCatalog;
import com.tamagochi.tamagochi.domain.lunch.LunchCatalog.Lunchbox;
import com.tamagochi.tamagochi.domain.lunch.Pantry;
import com.tamagochi.tamagochi.domain.tamagotchi.Tamagotchi;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.domain.yard.Yard;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.lunch.PantryRepository;
import com.tamagochi.tamagochi.repository.tamagotchi.TamagotchiRepository;
import com.tamagochi.tamagochi.repository.yard.YardRepository;
import com.tamagochi.tamagochi.service.common.OptimisticRetry;
import com.tamagochi.tamagochi.service.tower.ExpeditionGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

@Slf4j
@Service
@RequiredArgsConstructor
public class LunchService {
    public static final int MAX_COUNT_PER_REQUEST = 99;

    private final PantryRepository pantryRepository;
    private final YardRepository yardRepository;
    private final TamagotchiRepository tamagotchiRepository;
    private final ExpeditionGuard expeditionGuard;
    private final HamsterReward hamsterReward;
    private final OptimisticRetry retry;
    private final Clock clock;
    private final com.tamagochi.tamagochi.service.tamagotchi.PetGrowRecorder petGrowRecorder;

    public record LunchView(String id, String emoji, String name, int fruitCost, int satiety, boolean locked,
                            LunchCatalog.Unlock unlock) {}

    public record View(List<LunchView> catalog, Map<String, Integer> cupboard, Map<String, Integer> bag,
                       int bagUsed, int bagSlots, int fruit, int satiety, boolean onExpedition, int recovered,
                       int cupboardCount, int bagCount, boolean batchCooking) {}

    public View get(User user) {
        return retry.run(() -> view(user, pantry(user), 0));
    }

    public View cook(User user, String lunchId, Integer count) {
        return retry.run(() -> {
            Lunchbox box = lunchbox(lunchId);
            int n = count(count);
            if (!batchCooking(user)) n = 1;
            if (!unlocked(user, box)) throw new CodedException("LOCKED", "아직 만들 수 없는 도시락이에요.");
            Yard yard = yard(user);
            int cost = box.fruitCost() * n;
            if (yard.getFruit() < cost) throw new CodedException("NOT_ENOUGH_FRUIT", "열매가 모자라요.");
            yard.spendFruit(cost);
            Pantry pantry = pantry(user);
            pantry.addToCupboard(n);
            return view(user, pantry, 0);
        });
    }

    public View pack(User user, String lunchId, Integer count) {
        return retry.run(() -> {
            lunchbox(lunchId);
            int n = count(count);
            requireHome(user);
            Pantry pantry = pantry(user);
            pantry.pack(n, pantry.bagCapacity(bagBonus(user)));
            return view(user, pantry, 0);
        });
    }

    public View unpack(User user, String lunchId, Integer count) {
        return retry.run(() -> {
            lunchbox(lunchId);
            int n = count(count);
            requireHome(user);
            Pantry pantry = pantry(user);
            pantry.unpack(n);
            return view(user, pantry, 0);
        });
    }

    public View eat(User user, String lunchId) {
        return retry.run(() -> {
            Lunchbox box = lunchbox(lunchId);
            if (!onExpedition(user)) throw new CodedException("NOT_ON_EXPEDITION", "도시락은 탑에서만 먹을 수 있어요.");
            Tamagotchi pet = tamagotchiRepository.findActiveByUserId(user.getId())
                    .filter(p -> !p.isDead())
                    .orElseThrow(() -> new CodedException("NO_PET", "끄적이가 없어요."));
            if (pet.isFull()) throw new CodedException("FULL", "배가 불러서 더 먹을 수 없어요.");
            Pantry pantry = pantry(user);
            pantry.takeFromBag();
            java.time.LocalDateTime starveBefore = pet.getHungryStartedAt();
            int recovered = pet.refill(box.satiety());
            petGrowRecorder.cared(user.getId(), pet, 0, 0, starveBefore, null);
            return view(user, pantry, recovered);
        });
    }

    public View devGive(User user, String lunchId, int count) {
        return retry.run(() -> {
            lunchbox(lunchId);
            Pantry pantry = pantry(user);
            pantry.addToCupboard(count(count));
            return view(user, pantry, 0);
        });
    }

    public int migrateLegacyPantries() {
        List<Long> ids = pantryRepository.findAll().stream().filter(Pantry::hasLegacy).map(Pantry::getId).toList();
        int migrated = 0;
        for (Long id : ids) {
            try {
                boolean done = retry.run(() -> pantryRepository.findById(id).map(p -> migrate(p, p.getUser())).orElse(false));
                if (done) migrated++;
            } catch (RuntimeException e) {
                log.warn("예전 도시락을 바꾸지 못했어요 (다음에 읽을 때 다시 해요): pantry={}", id, e);
            }
        }
        return migrated;
    }

    private boolean unlocked(User user, Lunchbox box) {
        return true;
    }

    private boolean batchCooking(User user) {
        return hamsterReward.rescued(user);
    }

    private int bagBonus(User user) {
        return hamsterReward.rescued(user) ? HamsterReward.BAG_BONUS : 0;
    }

    private boolean migrate(Pantry pantry, User user) {
        return pantry.migrateLegacy(pantry.bagCapacity(bagBonus(user)));
    }

    private void requireHome(User user) {
        if (onExpedition(user)) throw new CodedException("ON_EXPEDITION", "탑에 가 있는 동안에는 가방을 챙길 수 없어요.");
    }

    private boolean onExpedition(User user) {
        return expeditionGuard.onExpedition(user);
    }

    private static Lunchbox lunchbox(String id) {
        return LunchCatalog.resolve(id).orElseThrow(() -> new CodedException("UNKNOWN_LUNCHBOX", "없는 도시락이에요."));
    }

    private static int count(Integer count) {
        int n = count == null ? 1 : count;
        if (n < 1 || n > MAX_COUNT_PER_REQUEST) {
            throw new CodedException("INVALID_COUNT", "개수는 1~" + MAX_COUNT_PER_REQUEST + "개로 해 주세요.");
        }
        return n;
    }

    private Pantry pantry(User user) {
        Pantry pantry = pantryRepository.findByUserId(user.getId())
                .orElseGet(() -> pantryRepository.save(new Pantry(user)));
        migrate(pantry, user);
        return pantry;
    }

    private Yard yard(User user) {
        return yardRepository.findByUserId(user.getId())
                .orElseGet(() -> yardRepository.save(new Yard(user, clock.instant())));
    }

    private View view(User user, Pantry pantry, int recovered) {
        List<LunchView> catalog = LunchCatalog.all().stream()
                .map(b -> new LunchView(b.id(), b.emoji(), b.name(), b.fruitCost(), b.satiety(), !unlocked(user, b), null))
                .toList();
        int satiety = tamagotchiRepository.findActiveByUserId(user.getId()).map(Tamagotchi::satiety).orElse(0);
        return new View(catalog, new TreeMap<>(pantry.getCupboard()), new TreeMap<>(pantry.getBag()),
                pantry.bagUsed(), pantry.bagCapacity(bagBonus(user)), yard(user).getFruit(), satiety, onExpedition(user), recovered,
                pantry.cupboardCount(), pantry.bagUsed(), batchCooking(user));
    }
}
