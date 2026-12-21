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

/**
 * 한 사람의 침공 상태 (유저마다 한 줄). 두 가지가 한 줄에 있다:
 * <ul>
 *   <li>지금 끄적이의 기록 (pet_public_id 의 것): 가진 응원카드 · 지켜 낸 횟수 · 다음 침공 시각 · 단계(기다림 / 카드 고르기 / 잡혀감) · 열려 있는 판.
 *       끄적이가 바뀌면(잡혀간 뒤 다시 시작 · 떠난 뒤 새 알) 처음으로 돌아간다</li>
 *   <li>잡혀가도 남는 것: 별 · 패시브 · 퀘스트 기록</li>
 * </ul>
 * 모든 일은 이 줄을 잠그고 차례로 한다 (InvasionStateRepository.lockByUserId).
 */
@Entity
@Table(name = "invasion_state", uniqueConstraints = @UniqueConstraint(name = "uk_invasion_state_user", columnNames = "user_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class InvasionState {

    public static final String WAIT = "WAIT";
    public static final String PICK = "PICK";
    public static final String CAPTURED = "CAPTURED";
    /** 사장을 처음 이긴 스타팅이 상처로 쓰러졌다: 남은 알에 나만의 끄적이를 그려야 다음으로 간다 (2026-12-11 주인) */
    public static final String FALLEN = "FALLEN";
    /** 열린 판의 종류: 그날의 침공 · 덤 침공 */
    public static final String DAILY = "DAILY";
    public static final String BONUS = "BONUS";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** 이 기록의 끄적이 (Tamagotchi.publicId). 비어 있으면 아직 시작하지 않았다 */
    @Column(name = "pet_public_id", length = 32)
    private String petPublicId;

    /** 그 끄적이의 스타팅 id (나만의 끄적이면 비어 있다) */
    @Column(name = "starter_id", length = 20)
    private String starterId;

    /** 그 끄적이가 값을 내고 그린 나만의 끄적이면 보관함의 id (OwnDoodle.publicId). 스타팅이면 비어 있다 */
    @Column(name = "own_doodle_id", length = 32)
    private String ownDoodleId;

    /** 앱이 나만의 끄적이를 부르는 이름의 머리 (own:&lt;보관함 id&gt;). 스타팅 id 와 한 자리에서 주고받는다 */
    public static final String OWN = "own:";

    /** 이 기록의 끄적이를 앱이 부르는 이름: 스타팅 id, 또는 own:&lt;보관함 id&gt; */
    public String runKey() {
        return starterId != null ? starterId : ownDoodleId != null ? OWN + ownDoodleId : null;
    }

    /** own:&lt;보관함 id&gt; 에서 보관함 id 를 꺼낸다 (스타팅 id 면 null) */
    public static String ownIdOf(String key) {
        return key != null && key.startsWith(OWN) && key.length() > OWN.length() ? key.substring(OWN.length()) : null;
    }

    /** 가진 응원카드 (쉼표, 얻은 차례) */
    @Column(name = "cards", length = 400)
    private String cards;

    /** 이번 끄적이로 지켜 낸 횟수 */
    @Column(name = "wins", nullable = false)
    private int wins;

    /** 다음 침공 시각 (한국 시각). 비어 있으면 아직 알이라 시계가 돌지 않는다 */
    @Column(name = "next_at")
    private LocalDateTime nextAt;

    /** WAIT | PICK | CAPTURED | FALLEN */
    @Column(name = "phase", nullable = false, length = 10)
    private String phase;

    /** 고를 카드 (PICK 일 때. 쉼표) */
    @Column(name = "offer", length = 200)
    private String offer;

    /** 지금까지 시작한 끄적이 수 - 1 (부서를 뽑는 씨앗) */
    @Column(name = "runs", nullable = false)
    private int runs;

    /** 이번 끄적이로 치른 판 수 (고를 카드를 뽑는 씨앗) */
    @Column(name = "fights", nullable = false)
    private int fights;

    /** 방금 잡혀가며 받은 별 (CAPTURED 일 때) */
    @Column(name = "gained", nullable = false)
    private int gained;

    /** 이번 침공을 이미 미뤘다 */
    @Column(name = "postponed", nullable = false)
    private boolean postponed;

    /** 열려 있는 판 (InvasionRules.Fight JSON). 비어 있으면 맞붙는 중이 아니다 */
    @Column(name = "fight_json", columnDefinition = "TEXT")
    private String fightJson;

    @Column(name = "fight_started_at")
    private LocalDateTime fightStartedAt;

    /** 열린 판의 종류 (DAILY | BONUS). 비어 있으면 DAILY */
    @Column(name = "fight_kind", length = 8)
    private String fightKind;

    /** 열린 판이 기술 싸움이다 (앱에서 차례마다 기술을 고른다: 끝내지 않은 판을 더 오래 기다려 준다) */
    @Column(name = "fight_manual")
    private Boolean fightManual;

    /**
     * 기술 싸움의 판 (2026-12-22 주인: 침공의 싸움을 기술을 고르는 싸움으로 전면 교체): 체력 · SP · 기술 · 부적 · 갈래.
     * 앱의 src/galrim/model.ts 의 Run 을 JSON 그대로 둔다 (판은 앱이 굴린다). 끄적이가 바뀌면 비운다
     */
    @Column(name = "skill_run", columnDefinition = "TEXT")
    private String skillRun;

    // ── 덤 침공 (가끔 오는 두 번째 침공: 져도 잡혀가지 않는다) ──

    /** 덤 침공을 굴린 날 (하루에 한 번 굴린다) */
    @Column(name = "bonus_day")
    private LocalDate bonusDay;

    /** 그날 덤 침공이 오는 시각. 비어 있으면 오늘은 없다 (안 왔거나, 이미 맞섰거나, 보냈다) */
    @Column(name = "bonus_at")
    private LocalDateTime bonusAt;

    /** 지금 고르는 카드가 덤 침공의 보상이다 (골라도 지켜 낸 횟수 · 다음 침공 시각은 그대로) */
    @Column(name = "offer_bonus")
    private Boolean offerBonus;

    // ── 잡혀가도 남는 것 ──

    @Column(name = "stars", nullable = false)
    private int stars;

    /** 찍은 패시브 (id:단계 를 쉼표로) */
    @Column(name = "passives", length = 300)
    private String passives;

    /** 보상을 받은 퀘스트 (쉼표) */
    @Column(name = "claimed", length = 400)
    private String claimed;

    /** 지켜 낸 횟수 (모든 끄적이를 합쳐) */
    @Column(name = "total", nullable = false)
    private int total;

    /** 한 끄적이로 가장 많이 지켜 낸 횟수 */
    @Column(name = "best_streak", nullable = false)
    private int bestStreak;

    /** 가장 많이 가졌던 카드 수 */
    @Column(name = "best_cards", nullable = false)
    private int bestCards;

    /** 지켜 냈을 때의 가장 높은 단계 (-1 이면 아직 지켜 낸 적이 없다) */
    @Column(name = "stage_win", nullable = false)
    private int stageWin;

    /** 카드를 다 터뜨리고 지켜 낸 적이 있다 */
    @Column(name = "perfect", nullable = false)
    private boolean perfect;

    /** 패시브를 찍어 본 적이 있다 */
    @Column(name = "learned", nullable = false)
    private boolean learned;

    /**
     * 보지 못한 채 일어난 일의 알림 (앱이 한 번 보여 주고 지운다). 없으면 null.
     * NEW_PET: 끄적이가 바뀌어 침공이 새로 시작됐다 (응원카드 · 지켜 낸 횟수가 처음으로, 침공 시각도 다시 잡혔다).
     * LEFT_*: 맞서다 끝내지 않고 나가서 한 번도 안 두드린 것으로 결판났다 (그날의 침공 WON · LOST, 덤 침공 BONUS_WON · BONUS_LOST)
     */
    /**
     * 사장을 처음 이긴 때 (잡혀가도 · 끄적이가 바뀌어도 남는다). 비어 있으면 아직 1부(스타팅)다:
     * (12/12 까지는 이때까지 잉크 발라 진화 · 나만의 끄적이 그리기를 잠갔다. 지금은 잠그지 않는다: 첫 한 마리는 늘 값이 없다)
     */
    @Column(name = "boss_beaten_at")
    private LocalDateTime bossBeatenAt;

    public boolean isBossBeaten() { return bossBeatenAt != null; }

    @Column(name = "notice", length = 20)
    private String notice;

    public static final String NOTICE_NEW_PET = "NEW_PET";
    public static final String NOTICE_LEFT_WON = "LEFT_WON", NOTICE_LEFT_LOST = "LEFT_LOST";
    public static final String NOTICE_LEFT_BONUS_WON = "LEFT_BONUS_WON", NOTICE_LEFT_BONUS_LOST = "LEFT_BONUS_LOST";

    /** 맞서다 나간 판의 알림 이름 */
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

    /** 빈 줄 (아직 어느 끄적이의 것도 아니다) */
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

    public Map<String, Integer> passiveLevels() {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (String p : split(passives)) {
            int at = p.indexOf(':');
            if (at > 0) out.put(p.substring(0, at), Integer.parseInt(p.substring(at + 1)));
        }
        return out;
    }

    /** 새 끄적이로 시작한다: 잡혀가도 남는 것(별 · 패시브 · 퀘스트 기록)은 그대로 둔다. nextAt 이 null 이면 아직 알이다. key: 스타팅 id 또는 own:&lt;보관함 id&gt; */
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
        this.skillRun = null;
        this.bonusAt = null;
        this.bonusDay = now.toLocalDate();   // 시작한 날에는 덤 침공이 오지 않는다 (막 깨어난 끄적이에게 기습하지 않는다)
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

    /** 열린 판을 기술 싸움으로 표시한다 */
    public void manualFight() {
        if (this.fightJson != null) this.fightManual = true;
    }

    /** 기술 싸움의 판을 적어 둔다 */
    public void saveSkillRun(String json, LocalDateTime now) {
        this.skillRun = json;
        this.updatedAt = now;
    }

    /**
     * 기술 싸움에서 지켜 낸 뒤 보상을 골랐다 (보상은 앱의 판에 들어 있다): 다시 기다린다. 악당의 직급이 오른다.
     * 덤 침공의 보상을 고르던 중이었으면 지켜 낸 횟수 · 다음 침공 시각은 그대로다
     */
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

    /** 그날의 덤 침공을 정한다 (at 이 null 이면 오늘은 안 온다) */
    public void rollBonus(LocalDate day, LocalDateTime at, LocalDateTime now) {
        this.bonusDay = day;
        this.bonusAt = at;
        this.updatedAt = now;
    }

    /** 덤 침공을 보냈다 (맞서지 않았다) */
    public void clearBonus(LocalDateTime now) {
        this.bonusAt = null;
        this.updatedAt = now;
    }

    /** 덤 침공이 끝났다: 이겼고 고를 카드가 있으면 고를 차례, 아니면 그대로 기다린다. 지켜 낸 횟수 · 다음 침공 시각 · 퀘스트 기록은 바뀌지 않는다 */
    public void bonusDone(List<String> offer, LocalDateTime now) {
        closeFight(now);
        this.bonusAt = null;
        if (offer != null && !offer.isEmpty()) {
            this.phase = PICK;
            this.offer = String.join(",", offer);
            this.offerBonus = true;
        }
    }

    /** 덤 침공의 보상 카드를 가졌다 (가질 수 있는 수를 넘으면 가장 오래된 것이 빠진다) */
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

    /**
     * 하루 이야기에서 주워 온 응원카드 한 장을 넣는다. 단계 · 침공 시각은 그대로다.
     * drop: 가방이 꽉 차서 대신 빠질 카드 (자리가 있으면 null). 이미 가진 카드면 아무것도 바꾸지 않고 false
     */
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

    /** 지켜 냈다: 카드 한 장을 고를 차례 */
    public void defended(List<String> offer, int stage, boolean burstAll, LocalDateTime now) {
        closeFight(now);
        this.phase = PICK;
        this.offer = String.join(",", offer);
        this.total++;
        this.bestStreak = Math.max(this.bestStreak, this.wins + 1);
        this.stageWin = Math.max(this.stageWin, stage);
        this.perfect = this.perfect || burstAll;
    }

    /** 사장을 처음 이겼지만 상처로 쓰러졌다: 잡혀갈 때처럼 별을 받고, 2부(나만의 끄적이)가 열린다. 고를 카드는 없다 */
    public void fallen(int gained, LocalDateTime now) {
        closeFight(now);
        this.phase = FALLEN;
        this.offer = null;
        this.gained = gained;
        this.stars += gained;
        this.total++;
        this.bestStreak = Math.max(this.bestStreak, this.wins + 1);
        this.stageWin = Math.max(this.stageWin, 2);
        if (this.bossBeatenAt == null) this.bossBeatenAt = now;
    }

    /** 잡혀갔다: 별을 받는다 */
    public void captured(int gained, LocalDateTime now) {
        closeFight(now);
        this.phase = CAPTURED;
        this.offer = null;
        this.gained = gained;
        this.stars += gained;
    }

    private void closeFight(LocalDateTime now) {
        this.fightJson = null;
        this.fightStartedAt = null;
        this.fightKind = null;
        this.fightManual = null;
        this.fights++;
        this.updatedAt = now;
    }

    /** 고른 카드를 갖고 다시 기다린다 (가질 수 있는 수를 넘으면 가장 오래된 것이 빠진다) */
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
