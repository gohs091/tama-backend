package com.tamagochi.tamagochi.service.gear;

import com.tamagochi.tamagochi.domain.gear.GearCatalog;
import com.tamagochi.tamagochi.domain.gear.GearCatalog.Attacks;
import com.tamagochi.tamagochi.domain.gear.GearCatalog.Weapon;
import com.tamagochi.tamagochi.domain.gear.GearInventory;
import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.domain.yard.Yard;
import com.tamagochi.tamagochi.exception.CodedException;
import com.tamagochi.tamagochi.repository.gear.GearInventoryRepository;
import com.tamagochi.tamagochi.repository.yard.YardRepository;
import com.tamagochi.tamagochi.service.common.OptimisticRetry;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class GearService {
    public record CatalogItem(String id, String emoji, String name, String slot, String style, String tier,
                              int fruitPrice, int unlockFloor, String unlockNpc,
                              Integer meleeDamage, Integer rangedDamage,
                              boolean owned, boolean equipped, boolean canBuy, String note) {}

    public record View(boolean provisional, String note, List<CatalogItem> catalog, List<String> owned,
                       String equippedWeaponId, Attacks attacks, int fruit) {}

    private final GearInventoryRepository gearInventoryRepository;
    private final YardRepository yardRepository;
    private final OptimisticRetry retry;
    private final Clock clock;

    public View get(User user) {
        return retry.run(() -> view(user, inventory(user)));
    }

    public View buy(User user, String itemId) {
        return retry.run(() -> {
            Weapon weapon = weapon(itemId);
            GearInventory inv = inventory(user);
            if (inv.owns(weapon.id())) throw new CodedException("ALREADY_OWNED", "이미 가지고 있어요.");
            Yard yard = yard(user);
            int cost = weapon.price().fruit();
            if (yard.getFruit() < cost) throw new CodedException("NOT_ENOUGH_FRUIT", "열매가 모자라요.");
            yard.spendFruit(cost);
            inv.add(weapon.id());
            return view(user, inv);
        });
    }

    public View equip(User user, String itemId) {
        return retry.run(() -> {
            String id = itemId == null || itemId.isBlank() ? null : weapon(itemId).id();
            GearInventory inv = inventory(user);
            inv.equipWeapon(id);
            return view(user, inv);
        });
    }

    public View devGive(User user, String itemId) {
        return retry.run(() -> {
            Weapon weapon = itemId == null || itemId.isBlank()
                    ? GearCatalog.weapon("wooden-brush").orElseThrow()
                    : weapon(itemId);
            GearInventory inv = inventory(user);
            if (!inv.owns(weapon.id())) inv.add(weapon.id());
            if (inv.equippedWeaponIdOrNone() == null) inv.equipWeapon(weapon.id());
            return view(user, inv);
        });
    }

    private static Weapon weapon(String id) {
        return GearCatalog.weapon(id).orElseThrow(() -> new CodedException("UNKNOWN_GEAR", "없는 무기예요."));
    }

    private GearInventory inventory(User user) {
        return gearInventoryRepository.findByUserId(user.getId())
                .orElseGet(() -> gearInventoryRepository.save(new GearInventory(user)));
    }

    private Yard yard(User user) {
        return yardRepository.findByUserId(user.getId())
                .orElseGet(() -> yardRepository.save(new Yard(user, clock.instant())));
    }

    private View view(User user, GearInventory inv) {
        String equipped = inv.equippedWeaponIdOrNone();
        List<String> owned = new ArrayList<>(inv.ownedIds());
        owned.sort(String::compareTo);
        int fruit = yard(user).getFruit();
        List<CatalogItem> catalog = GearCatalog.weapons().stream().map(w -> {
            boolean has = inv.owns(w.id());
            return new CatalogItem(w.id(), w.emoji(), w.name(), w.slot().name(), w.style().name(), w.tier().name(),
                    w.price().fruit(), w.unlockFloor(), w.unlockNpc(), w.meleeDamage(), w.rangedDamage(),
                    has, w.id().equals(equipped), !has && fruit >= w.price().fruit(), w.note());
        }).toList();
        return new View(GearCatalog.provisional(), GearCatalog.note(), catalog, owned, equipped,
                GearCatalog.attacks(equipped), fruit);
    }
}
