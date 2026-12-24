package com.tamagochi.tamagochi.domain.invasion;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Entity
@Table(name = "invasion_state", uniqueConstraints = @UniqueConstraint(name = "uk_invasion_state_user", columnNames = "user_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class InvasionState {

    public static final String WAIT = "WAIT";
    public static final String PICK = "PICK";
    public static final String CAPTURED = "CAPTURED";
    public static final String FALLEN = "FALLEN";
    public static final String DAILY = "DAILY";
    public static final String BONUS = "BONUS";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "pet_public_id", length = 32)
    private String petPublicId;

    @Column(name = "starter_id", length = 20)
    private String starterId;

    @Column(name = "own_doodle_id", length = 32)
    private String ownDoodleId;

    public static final String OWN = "own:";

    public String runKey() {
        return starterId != null ? starterId : ownDoodleId != null ? OWN + ownDoodleId : null;
    }

    public static String ownIdOf(String key) {
        return key != null && key.startsWith(OWN) && key.length() > OWN.length() ? key.substring(OWN.length()) : null;
    }

    @Column(name = "cards", length = 400)
    private String cards;

    @Column(name = "wins", nullable = false)
    private int wins;

    @Column(name = "next_at")
    private LocalDateTime nextAt;

    @Column(name = "phase", nullable = false, length = 10)
    private String phase;

    @Column(name = "offer", length = 200)
    private String offer;

    @Column(name = "runs", nullable = false)
    private int runs;

    @Column(name = "fights", nullable = false)
    private int fights;

    @Column(name = "gained", nullable = false)
    private int gained;

    @Column(name = "postponed", nullable = false)
    private boolean postponed;

    @Column(name = "fight_json", columnDefinition = "TEXT")
    private String fightJson;

    @Column(name = "fight_started_at")
    private LocalDateTime fightStartedAt;

    @Column(name = "fight_kind", length = 8)
    private String fightKind;

    @Column(name = "fight_manual")
    private Boolean fightManual;

    @Column(name = "fight_corner")
    private Boolean fightCorner;

    @Column(name = "fought_on")
    private LocalDate foughtOn;

    @Column(name = "skill_run", columnDefinition = "TEXT")
    private String skillRun;

    @Column(name = "cornered")
    private Boolean cornered;

    @Column(name = "corner_items")
    private Integer cornerItems;

    @Column(name = "bonus_day")
    private LocalDate bonusDay;

    @Column(name = "bonus_at")
    private LocalDateTime bonusAt;

    @Column(name = "offer_bonus")
    private Boolean offerBonus;

    @Column(name = "stars", nullable = false)
    private int stars;

    @Column(name = "passives", length = 300)
    private String passives;

    @Column(name = "claimed", length = 400)
    private String claimed;

    @Column(name = "total", nullable = false)
    private int total;

    @Column(name = "best_streak", nullable = false)
    private int bestStreak;

    @Column(name = "best_cards", nullable = false)
    private int bestCards;

    @Column(name = "stage_win", nullable = false)
    private int stageWin;

    @Column(name = "perfect", nullable = false)
    private boolean perfect;

    @Column(name = "learned", nullable = false)
    private boolean learned;

    @Column(name = "boss_beaten_at")
    private LocalDateTime bossBeatenAt;

    public boolean isBossBeaten() { return bossBeatenAt != null; }

    @Column(name = "notice", length = 20)
    private String notice;

    public static final String NOTICE_NEW_PET = "NEW_PET";
    public static final String NOTICE_LEFT_WON = "LEFT_WON", NOTICE_LEFT_LOST = "LEFT_LOST";
    public static final String NOTICE_LEFT_BONUS_WON = "LEFT_BONUS_WON", NOTICE_LEFT_BONUS_LOST = "LEFT_BONUS_LOST";

    public static String leftNotice(boolean bonus, boolean won) {
        return bonus ? (won ? NOTICE_LEFT_BONUS_WON : NOTICE_LEFT_BONUS_LOST) : (won ? NOTICE_LEFT_WON : NOTICE_LEFT_LOST);
    }

    public void note(String notice, LocalDateTime now) {
        this.notice = notice;
        this.updatedAt = now;
    }

    public void clearNotice(LocalDateTime now) {
        if (this.notice == null) return;
        this.notice = null;
        this.updatedAt = now;
    }

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public static InvasionState blank(Long userId, LocalDateTime now) {
        InvasionState s = new InvasionState();
        s.userId = userId;
        s.phase = WAIT;
        s.stageWin = -1;
        s.createdAt = now;
        s.updatedAt = now;
        return s;
    }

    private static List<String> split(String csv) {
        return csv == null || csv.isBlank() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(csv.split(",")));
    }

    public List<String> cardList() { return split(cards); }
    public List<String> offerList() { return split(offer); }
    public List<String> claimedList() { return split(claimed); }
    public boolean isFighting() { return fightJson != null; }
    public boolean isBonusFight() { return fightJson != null && BONUS.equals(fightKind); }
    public boolean isOfferBonus() { return Boolean.TRUE.equals(offerBonus); }
    public boolean isManualFight() { return fightJson != null && Boolean.TRUE.equals(fightManual); }

    public boolean isCornerFight() { return fightJson != null && Boolean.TRUE.equals(fightCorner); }
    public boolean isCornered() { return Boolean.TRUE.equals(cornered); }
    public int cornerItemsBought() { return cornerItems == null ? 0 : cornerItems; }

    public Map<String, Integer> passiveLevels() {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (String p : split(passives)) {
            int at = p.indexOf(':');
            if (at > 0) out.put(p.substring(0, at), Integer.parseInt(p.substring(at + 1)));
        }
        return out;
    }

    public void startRun(String petPublicId, String key, List<String> firstCards, LocalDateTime nextAt, LocalDateTime now) {
        if (this.petPublicId != null) this.runs++;
        this.petPublicId = petPublicId;
        this.ownDoodleId = ownIdOf(key);
        this.starterId = this.ownDoodleId == null ? key : null;
        this.cards = String.join(",", firstCards);
        this.wins = 0;
        this.nextAt = nextAt;
        this.phase = WAIT;
        this.offer = null;
        this.fights = 0;
        this.gained = 0;
        this.postponed = false;
        this.fightJson = null;
        this.fightStartedAt = null;
        this.fightKind = null;
        this.fightManual = null;
        this.fightCorner = null;
        this.skillRun = null;
        clearCorner();
        this.bonusAt = null;
        this.bonusDay = now.toLocalDate();
        this.offerBonus = false;
        this.bestCards = Math.max(this.bestCards, firstCards.size());
        this.updatedAt = now;
    }

    public void schedule(LocalDateTime nextAt, LocalDateTime now) {
        this.nextAt = nextAt;
        this.updatedAt = now;
    }

    public void postponeTo(LocalDateTime nextAt, LocalDateTime now) {
        this.nextAt = nextAt;
        this.postponed = true;
        this.updatedAt = now;
    }

    public void openFight(String fightJson, String kind, LocalDateTime now) {
        this.fightJson = fightJson;
        this.fightStartedAt = now;
        this.fightKind = kind;
        this.updatedAt = now;
    }

    public void manualFight() {
        if (this.fightJson != null) this.fightManual = true;
    }

    public void cornerFight() {
        if (this.fightJson != null) this.fightCorner = true;
    }

    public void saveSkillRun(String json, LocalDateTime now) {
        this.skillRun = json;
        this.updatedAt = now;
    }

    public void rewarded(LocalDateTime nextAt, LocalDateTime now) {
        boolean bonus = isOfferBonus();
        this.phase = WAIT;
        this.offer = null;
        this.offerBonus = false;
        if (!bonus) {
            this.wins++;
            this.nextAt = nextAt;
            this.postponed = false;
        }
        this.updatedAt = now;
    }

    public void rollBonus(LocalDate day, LocalDateTime at, LocalDateTime now) {
        this.bonusDay = day;
        this.bonusAt = at;
        this.updatedAt = now;
    }

    public void clearBonus(LocalDateTime now) {
        this.bonusAt = null;
        this.updatedAt = now;
    }

    public void bonusDone(List<String> offer, LocalDateTime now) {
        closeFight(now);
        this.bonusAt = null;
        if (offer != null && !offer.isEmpty()) {
            this.phase = PICK;
            this.offer = String.join(",", offer);
            this.offerBonus = true;
        }
    }

    public void pickedBonus(String card, int maxCards, LocalDateTime now) {
        List<String> mine = cardList();
        mine.add(card);
        while (mine.size() > maxCards) mine.remove(0);
        this.cards = String.join(",", mine);
        this.phase = WAIT;
        this.offer = null;
        this.offerBonus = false;
        this.bestCards = Math.max(this.bestCards, mine.size());
        this.updatedAt = now;
    }

    public boolean gift(String card, String drop, LocalDateTime now) {
        List<String> mine = cardList();
        if (mine.contains(card)) return false;
        if (drop != null) mine.remove(drop);
        mine.add(card);
        this.cards = String.join(",", mine);
        this.bestCards = Math.max(this.bestCards, mine.size());
        this.updatedAt = now;
        return true;
    }

    public void defended(List<String> offer, int stage, boolean burstAll, LocalDateTime now) {
        closeFight(now);
        clearCorner();
        this.phase = PICK;
        this.offer = String.join(",", offer);
        this.total++;
        this.bestStreak = Math.max(this.bestStreak, this.wins + 1);
        this.stageWin = Math.max(this.stageWin, stage);
        this.perfect = this.perfect || burstAll;
    }

    public void fallen(int gained, LocalDateTime now) {
        closeFight(now);
        clearCorner();
        this.phase = FALLEN;
        this.offer = null;
        this.gained = gained;
        this.stars += gained;
        this.total++;
        this.bestStreak = Math.max(this.bestStreak, this.wins + 1);
        this.stageWin = Math.max(this.stageWin, 2);
        if (this.bossBeatenAt == null) this.bossBeatenAt = now;
    }

    public void captured(int gained, LocalDateTime now) {
        closeFight(now);
        clearCorner();
        this.phase = CAPTURED;
        this.offer = null;
        this.gained = gained;
        this.stars += gained;
    }

    public void cornered(LocalDateTime nextAt, LocalDateTime now) {
        closeFight(now);
        this.cornered = true;
        this.cornerItems = 0;
        this.nextAt = nextAt;
        this.postponed = false;
    }

    public void boughtCornerItem(LocalDateTime now) {
        this.cornerItems = cornerItemsBought() + 1;
        this.updatedAt = now;
    }

    private void clearCorner() {
        this.cornered = false;
        this.cornerItems = 0;
    }

    private void closeFight(LocalDateTime now) {
        if (!isBonusFight() && this.fightStartedAt != null) this.foughtOn = this.fightStartedAt.toLocalDate();
        this.fightJson = null;
        this.fightStartedAt = null;
        this.fightKind = null;
        this.fightManual = null;
        this.fightCorner = null;
        this.fights++;
        this.updatedAt = now;
    }

    public void picked(String card, int maxCards, LocalDateTime nextAt, LocalDateTime now) {
        List<String> mine = cardList();
        mine.add(card);
        while (mine.size() > maxCards) mine.remove(0);
        this.cards = String.join(",", mine);
        this.wins++;
        this.phase = WAIT;
        this.offer = null;
        this.nextAt = nextAt;
        this.postponed = false;
        this.bestCards = Math.max(this.bestCards, mine.size());
        this.updatedAt = now;
    }

    public void setPassives(Map<String, Integer> levels, int stars, LocalDateTime now) {
        StringBuilder sb = new StringBuilder();
        levels.forEach((id, lv) -> { if (lv > 0) sb.append(sb.isEmpty() ? "" : ",").append(id).append(':').append(lv); });
        this.passives = sb.isEmpty() ? null : sb.toString();
        this.stars = stars;
        if (!levels.isEmpty()) this.learned = true;
        this.updatedAt = now;
    }

    public void claim(String quest, LocalDateTime now) {
        List<String> got = claimedList();
        got.add(quest);
        this.claimed = String.join(",", got);
        this.updatedAt = now;
    }
}
