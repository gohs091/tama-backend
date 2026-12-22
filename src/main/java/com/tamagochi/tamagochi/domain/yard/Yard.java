package com.tamagochi.tamagochi.domain.yard;

import com.tamagochi.tamagochi.domain.user.User;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Entity
@Table(name = "yard")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Yard {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(nullable = false)
    private int fruit;

    @Column(nullable = false)
    private Instant plantedAt;

    private String background;

    private LocalDate boostDate;
    private Integer boostCount;

    @Version
    private Long version;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "yard_prop", joinColumns = @JoinColumn(name = "yard_id"))
    @MapKeyColumn(name = "prop_id")
    @Column(name = "count", nullable = false)
    private Map<String, Integer> props = new HashMap<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "yard_slot", joinColumns = @JoinColumn(name = "yard_id"))
    @MapKeyColumn(name = "slot")
    @Column(name = "prop_id", nullable = false)
    private Map<String, String> slots = new HashMap<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "yard_background", joinColumns = @JoinColumn(name = "yard_id"))
    @Column(name = "background_id", nullable = false)
    private Set<String> backgrounds = new HashSet<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "yard_room_pos", joinColumns = @JoinColumn(name = "yard_id"))
    @MapKeyColumn(name = "slot")
    @Column(name = "pos", nullable = false)
    private Map<String, String> roomPos = new HashMap<>();

    public Yard(User user, Instant now) {
        this.user = user;
        this.plantedAt = now.minus(YardCatalog.GROW);
    }

    public Duration remaining(Instant now) {
        Duration left = Duration.between(now, plantedAt.plus(YardCatalog.GROW));
        return left.isNegative() ? Duration.ZERO : left;
    }

    public boolean ripe(Instant now) {
        return remaining(now).isZero();
    }

    public int harvest(Instant now) {
        if (!ripe(now)) throw new IllegalStateException("아직 자라는 중이에요.");
        fruit += YardCatalog.HARVEST;
        plantedAt = now;
        return YardCatalog.HARVEST;
    }

    public int boostsLeft(LocalDate today) {
        int used = today.equals(boostDate) && boostCount != null ? boostCount : 0;
        return Math.max(0, YardCatalog.BOOST_PER_DAY - used);
    }

    public void boost(LocalDate today, Instant now) {
        if (ripe(now)) throw new IllegalStateException("이미 다 자랐어요. 화분을 눌러 따 주세요.");
        int left = boostsLeft(today);
        if (left <= 0) throw new IllegalStateException("오늘은 더 바로 자라게 할 수 없어요.");
        boostCount = YardCatalog.BOOST_PER_DAY - left + 1;
        boostDate = today;
        plantedAt = now.minus(YardCatalog.GROW);
    }

    public void addFruit(int n) {
        if (n > 0) fruit += n;
    }

    public int takeAllFruit() {
        int all = fruit;
        fruit = 0;
        return all;
    }

    public void spendFruit(int n) {
        if (fruit < n) throw new IllegalStateException("열매가 모자라요.");
        fruit -= n;
    }

    public void buyProp(String propId) {
        spendFruit(YardCatalog.propPrice(propId));
        addProp(propId);
    }

    public void addProp(String propId) {
        props.merge(propId, 1, Integer::sum);
    }

    public int owned(String propId) {
        return props.getOrDefault(propId, 0);
    }

    public int stored(String propId) {
        long placed = slots.values().stream().filter(propId::equals).count();
        return owned(propId) - (int) placed;
    }

    public void place(String slot, String propId) {
        YardCatalog.requireSlot(slot);
        if (propId == null || propId.isBlank()) {
            slots.remove(slot);
            if (!"r-bed".equals(slot)) roomPos.remove(slot);
            return;
        }
        YardCatalog.requireFit(slot, propId);
        if (propId.equals(slots.get(slot))) return;
        if (stored(propId) <= 0) throw new IllegalStateException("보관 중인 소품이 아니에요.");
        slots.put(slot, propId);
    }

    public void moveRoom(String slot, int x, int y) {
        int[] p = YardCatalog.clampRoomPos(slot, x, y);
        if (!slots.containsKey(slot) && !"r-bed".equals(slot)) throw new IllegalStateException("빈 자리예요.");
        roomPos.put(slot, p[0] + "," + p[1]);
    }

    public boolean ownsBackground(String background, String ownFaction) {
        return Objects.equals(background, ownFaction) || backgrounds.contains(background);
    }

    public void addBackground(String background) {
        YardCatalog.requireBackground(background);
        backgrounds.add(background);
    }

    public void useBackground(String background, String ownFaction) {
        if (background == null || background.isBlank() || background.equals(ownFaction)) {
            this.background = null;
            return;
        }
        YardCatalog.requireBackground(background);
        if (!backgrounds.contains(background)) throw new IllegalStateException("아직 갖고 있지 않은 배경이에요.");
        this.background = background;
    }
}
