package com.tamagochi.tamagochi.domain.gear;

import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

@Entity
@Table(name = "gear_inventory")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class GearInventory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Version
    private Long version;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "gear_owned", joinColumns = @JoinColumn(name = "gear_inventory_id"))
    @MapKeyColumn(name = "item_id", length = 40)
    @Column(name = "upgrade_level", nullable = false)
    private Map<String, Integer> owned = new HashMap<>();

    @Column(name = "equipped_weapon_id", length = 40)
    private String equippedWeaponId;

    public GearInventory(User user) {
        this.user = user;
    }

    public boolean owns(String itemId) {
        return itemId != null && owned.containsKey(itemId);
    }

    public Set<String> ownedIds() {
        return Set.copyOf(owned.keySet());
    }

    public void add(String itemId) {
        if (owns(itemId)) throw new CodedException("ALREADY_OWNED", "이미 가지고 있어요.");
        owned.put(itemId, 0);
    }

    public void equipWeapon(String itemId) {
        if (itemId == null || itemId.isBlank()) {
            this.equippedWeaponId = null;
            return;
        }
        if (!owns(itemId)) throw new CodedException("NOT_OWNED", "가지고 있지 않은 무기예요.");
        this.equippedWeaponId = itemId;
    }

    public String equippedWeaponIdOrNone() {
        return owns(equippedWeaponId) ? equippedWeaponId : null;
    }
}
