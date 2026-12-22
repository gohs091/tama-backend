package com.tamagochi.tamagochi.domain.lunch;

import com.tamagochi.tamagochi.domain.user.User;
import com.tamagochi.tamagochi.exception.CodedException;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.HashMap;
import java.util.Map;

@Entity
@Table(name = "pantry")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Pantry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(name = "bag_slots", nullable = false)
    private int bagSlots = LunchCatalog.defaultBagSlots();

    @Version
    private Long version;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "pantry_cupboard", joinColumns = @JoinColumn(name = "pantry_id"))
    @MapKeyColumn(name = "lunch_id", length = 40)
    @Column(name = "count", nullable = false)
    private Map<String, Integer> cupboard = new HashMap<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "pantry_bag", joinColumns = @JoinColumn(name = "pantry_id"))
    @MapKeyColumn(name = "lunch_id", length = 40)
    @Column(name = "count", nullable = false)
    private Map<String, Integer> bag = new HashMap<>();

    public Pantry(User user) {
        this.user = user;
    }

    public int bagCapacity(int bonusSlots) {
        return Math.min(LunchCatalog.maxBagSlots(), bagSlots + Math.max(0, bonusSlots));
    }

    public int cupboardCount() {
        return units(cupboard);
    }

    public int bagUsed() {
        return units(bag);
    }

    public boolean hasLegacy() {
        return hasOtherKey(cupboard) || hasOtherKey(bag);
    }

    public boolean migrateLegacy(int capacity) {
        if (!hasLegacy()) return false;
        int inCupboard = units(cupboard);
        int inBag = units(bag);
        int overflow = Math.max(0, inBag - Math.max(0, capacity));
        set(cupboard, inCupboard + overflow);
        set(bag, inBag - overflow);
        return true;
    }

    public void addToCupboard(int count) {
        if (count > 0) cupboard.merge(LunchCatalog.id(), count, Integer::sum);
    }

    public void pack(int count, int capacity) {
        if (count(cupboard) < count) throw new CodedException("NOT_IN_CUPBOARD", "찬장에 그만큼 없어요.");
        if (bagUsed() + count > capacity) throw new CodedException("BAG_FULL", "가방에 자리가 없어요.");
        set(cupboard, count(cupboard) - count);
        bag.merge(LunchCatalog.id(), count, Integer::sum);
    }

    public void unpack(int count) {
        if (count(bag) < count) throw new CodedException("NOT_IN_BAG", "가방에 그만큼 없어요.");
        set(bag, count(bag) - count);
        cupboard.merge(LunchCatalog.id(), count, Integer::sum);
    }

    public void takeFromBag() {
        if (count(bag) < 1) throw new CodedException("NOT_IN_BAG", "가방에 도시락이 없어요.");
        set(bag, count(bag) - 1);
    }

    private static int count(Map<String, Integer> of) {
        return Math.max(0, of.getOrDefault(LunchCatalog.id(), 0));
    }

    private static int units(Map<String, Integer> of) {
        int sum = 0;
        for (Map.Entry<String, Integer> e : of.entrySet()) {
            int n = e.getValue() == null ? 0 : Math.max(0, e.getValue());
            sum += n * LunchCatalog.unitsPer(e.getKey());
        }
        return sum;
    }

    private static boolean hasOtherKey(Map<String, Integer> of) {
        return of.keySet().stream().anyMatch(k -> !LunchCatalog.id().equals(k));
    }

    private static void set(Map<String, Integer> of, int count) {
        of.keySet().removeIf(k -> !LunchCatalog.id().equals(k));
        if (count > 0) of.put(LunchCatalog.id(), count);
        else of.remove(LunchCatalog.id());
    }
}
