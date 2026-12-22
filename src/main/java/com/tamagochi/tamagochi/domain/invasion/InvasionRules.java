package com.tamagochi.tamagochi.domain.invasion;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamagochi.tamagochi.domain.battle.BattleSkill;
import com.tamagochi.tamagochi.domain.sticker.StickerCatalog;
import com.tamagochi.tamagochi.domain.sticker.StickerTier;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * 침공의 규칙 표 (resources/invasion/invasion-rules.json) 와 셈.
 * <p>
 * 전투는 자동 + 연타 응원 (2026-12-04 주인 확정): 한 판 = 한 번 맞붙기. 양쪽에 기본 숫자가 있고(키운 단계 · 악당의 직급),
 * 응원카드는 터지면 "+숫자" 하나만 한다. 내 카드는 응원 시간 동안 두드린 만큼 차례로 터지고, 악당은 정해진 때에 제 카드를 쓴다.
 * 시간이 끝났을 때 숫자가 큰 쪽이 이긴다. 같으면 지켜 낸 것이다. 운은 없다. 앱의 src/invasion/cheer.ts 와 같은 셈이다.
 * <p>
 * 값은 모두 표에 있다. 깨진 값은 로딩에서 예외를 던진다 (InvasionRulesTest 가 지금 파일을 읽어 본다).
 */
public final class InvasionRules {

    static final String RESOURCE = "/invasion/invasion-rules.json";
    private static final StickerTier[] TIERS = StickerTier.values();
    private static final Set<String> PACES = Set.of("early", "even", "late");
    private static final Set<String> METRICS = Set.of("total", "bestCards", "bestStreak", "stage", "perfect", "learned");
    private static final Map<StickerTier, String> GRADE = Map.of(StickerTier.BASIC, "c", StickerTier.STAR, "u", StickerTier.SHINY, "r", StickerTier.RAINBOW, "sr");

    /** 부서: 생김새(앱의 그림)와 싸우는 버릇(카드를 쓰는 때)을 정한다 */
    public record Dept(String id, String name, String pace, List<String> cards, BattleSkill skill) {}

    /** 패시브 한 노드. before: 같은 가지의 앞 노드 (맨 앞이면 null) */
    public record Passive(String id, String branch, List<Integer> costs, String before) {}

    public record Quest(String id, String name, String metric, int arg, int goal, int ink) {}

    /**
     * 응원카드 한 장: 터지면 plus 를 더한다. grade 는 화면의 테두리 색 (c · u · r · sr).
     * kind 는 성질 (fast 빠름 · turn 역전 · heavy 마무리). behind: 터지는 순간 내 기세가 악당보다 낮을 때 더하는 숫자 (역전만 plus 보다 크다).
     * weight: 게이지에서 차지하는 몫 (무거울수록 많이 두드려야 터진다)
     */
    public record Card(String id, String name, int plus, String grade, String kind, int behind, int weight) {}

    /** 성질 하나: 등급의 숫자에 mul 을 곱한다. behindMul 은 밀릴 때의 배수 (없으면 0) */
    public record Kind(String id, double mul, double behindMul, int weight) {}

    /** 성질의 차례: 카드는 이 차례로 터진다 */
    public static final List<String> KINDS = List.of("fast", "turn", "heavy");

    /** 악당의 카드: 응원 시간이 시작되고 at(ms) 뒤에 쓴다 */
    public record FoeCard(String id, String name, int plus, int at) {}

    /**
     * 맞붙을 판의 숫자 (맞서기를 누른 순간 굳힌다: 그 뒤에 진화하거나 패시브를 찍어도 이 판은 그대로다).
     * stage · foeStage: 서는 모습 (0 ~ 2). cards 는 터지는 순서 (성질 차례 → 작은 숫자부터). fullTaps 는 카드를 다 터뜨리는 데 드는 연타 수.
     * myBase 는 판에 쓰는 내 기본 숫자. fullBase 는 아프지 않았다면의 숫자 (단계 + 소화), sick 이면 myBase 가 그보다 작다
     */
    public record Fight(String deptId, int stage, int foeStage, int myBase, int foeBase, List<Card> cards, List<FoeCard> foeCards, int windowMs, int fullTaps,
                        int fullBase, boolean sick, List<Act> acts) {}

    /**
     * 한 합 (세 합으로 나눈 판). mine · foe: 이 합에 터지는 내 카드 · 악당이 쓰는 카드의 번호 (cards · foeCards 의 차례).
     * 내 카드가 없는 합은 두드리지 않고 지나간다 (windowMs · fullTaps 가 0). name: 1합 · 2합 · 결판
     */
    public record Act(String name, List<Integer> mine, List<Integer> foe, int windowMs, int fullTaps) {}

    /** 내 기본 숫자가 어디서 오나: 단계 + 소화 = full, 아프면 깎여서 base */
    public record Power(int stageBase, int digestPlus, int full, int base, boolean sick) {}

    /**
     * 패시브의 값 (앱이 이것으로 드는 별 · 설명 글의 숫자를 보여 준다: 값은 이 표 한 곳에만 둔다).
     * costs: 패시브마다 단계별로 드는 별. toughMs · vigorPct · quickTaps · latePct: 단계 하나마다의 크기. firstCount: 처음 카드 수
     */
    public record PassiveRule(Map<String, List<Integer>> costs, int toughMs, int vigorPct, int quickTaps, int latePct, int firstCount) {}

    /** 판의 끝: 터뜨린 카드 수 · 양쪽 숫자 · 지켜 냈는지 */
    public record Result(int burst, int myPow, int foePow, boolean won) {}

    private final StickerCatalog catalog;
    private final LocalTime dailyAt;
    private final int soonSeconds, postponeSeconds, quietFrom, quietTo, fightGraceSeconds, manualGraceSeconds;
    private final double foeAccel, bonusChance, bonusChancePerLate, bonusCardChance;
    private final int bonusFromHour, bonusToHour, bonusInk;
    /** 기술 싸움으로 지켜 냈을 때의 잉크: 직급마다 · 사장 */
    private final int[] winInkByRank;
    private final int winInkBoss;
    private final List<StickerTier> bonusTiers;
    private final int windowMs, tapsBase, maxTapsPerSec;
    private final double tapsPerWeight;
    private final int actWindowBase, actWindowPerCard, actWindowCap, actTapsBase;
    private final double actTapsPerWeight;
    private final Map<String, Kind> kindOf;
    private final int[] myBase, foeGrownAt;
    private final double digestRate, sickMul;
    private final int foeStart, foePerWin, foeMaxCards;
    private final Map<StickerTier, Integer> plus;
    private final double foeMul;
    private final List<String> firstCards;
    private final int firstCount, maxCards, offer;
    private final Map<StickerTier, Double> tierOdds, luckShift;
    private final Map<String, String> starterBody;
    private final List<String> ranks;
    private final List<Dept> depts;
    private final int starBase, starPerWin, starAdult;
    private final Map<String, Passive> passives;
    private final int toughMs, vigorPct, quickTaps, latePct;
    private final List<Quest> quests;

    public static InvasionRules load(StickerCatalog catalog) {
        try (InputStream in = InvasionRules.class.getResourceAsStream(RESOURCE)) {
            if (in == null) throw new IllegalStateException(RESOURCE + " 이 없어요");
            return new InvasionRules(new ObjectMapper().readTree(in), catalog);
        } catch (IOException e) {
            throw new UncheckedIOException(RESOURCE + " 을 읽지 못했어요", e);
        }
    }

    /** 깨진 값은 예외를 던진다 */
    public InvasionRules(JsonNode root, StickerCatalog catalog) {
        this.catalog = catalog;
        try {
            dailyAt = LocalTime.parse(root.path("dailyAt").asText());
        } catch (RuntimeException e) {
            throw bad("dailyAt 은 20:00 꼴이어야 해요");
        }
        soonSeconds = positive(root, "soonSeconds");
        postponeSeconds = positive(root, "postponeSeconds");
        quietFrom = root.path("quiet").path("from").asInt(-1);
        quietTo = root.path("quiet").path("to").asInt(-1);
        if (quietFrom < 0 || quietFrom > 23 || quietTo < 0 || quietTo > 23 || quietFrom <= quietTo) throw bad("quiet 는 밤(from) → 다음 날 아침(to) 이어야 해요");
        fightGraceSeconds = positive(root, "fightGraceSeconds");
        manualGraceSeconds = positive(root, "manualGraceSeconds");
        windowMs = positive(root, "windowMs");
        tapsBase = positive(root.path("taps"), "base");
        tapsPerWeight = root.path("taps").path("perWeight").asDouble(-1);
        if (tapsPerWeight < 0) throw bad("taps.perWeight 가 이상해요");
        JsonNode acts = root.path("acts");
        actWindowBase = positive(acts.path("windowMs"), "base");
        actWindowPerCard = acts.path("windowMs").path("perCard").asInt(-1);
        actWindowCap = positive(acts.path("windowMs"), "cap");
        actTapsBase = positive(acts.path("taps"), "base");
        actTapsPerWeight = acts.path("taps").path("perWeight").asDouble(-1);
        if (actWindowPerCard < 0 || actTapsPerWeight < 0 || actWindowCap < actWindowBase) throw bad("acts 가 이상해요");
        Map<String, Kind> kinds = new LinkedHashMap<>();
        for (String id : KINDS) {
            JsonNode k = root.path("kinds").path(id);
            Kind kind = new Kind(id, k.path("mul").asDouble(-1), k.path("behindMul").asDouble(0), k.path("weight").asInt(0));
            if (kind.mul() <= 0 || kind.weight() <= 0 || kind.behindMul() < 0) throw bad("kinds." + id + " 가 이상해요");
            for (JsonNode c : k.path("cards")) {
                if (catalog.sticker(c.asText()).isEmpty()) throw bad("kinds." + id + " 에 모르는 카드: " + c.asText());
                if (kinds.put(c.asText(), kind) != null) throw bad("카드 " + c.asText() + " 가 두 성질에 들어 있어요");
            }
        }
        for (StickerCatalog.Sticker s : catalog.stickers()) if (!kinds.containsKey(s.id())) throw bad("카드 " + s.id() + " 의 성질(kinds)이 없어요");
        kindOf = Map.copyOf(kinds);
        maxTapsPerSec = positive(root, "maxTapsPerSec");
        myBase = ints(root.path("myBase"));
        if (myBase.length != 3) throw bad("myBase 는 세 단계에 하나씩이어야 해요");
        digestRate = root.path("digestRate").asDouble(-1);
        sickMul = root.path("sickMul").asDouble(-1);
        if (digestRate < 0 || sickMul <= 0 || sickMul > 1) throw bad("digestRate · sickMul 이 이상해요");
        foeStart = root.path("foeBase").path("start").asInt(-1);
        foePerWin = root.path("foeBase").path("perWin").asInt(-1);
        foeAccel = root.path("foeBase").path("accel").asDouble(0);
        if (foeStart < 0 || foePerWin < 0 || foeAccel < 0) throw bad("foeBase 가 이상해요");
        JsonNode bn = root.path("bonus");
        bonusChance = bn.path("chance").asDouble(-1);
        bonusChancePerLate = bn.path("chancePerLate").asDouble(0);
        bonusFromHour = bn.path("fromHour").asInt(-1);
        bonusToHour = bn.path("toHour").asInt(-1);
        bonusInk = bn.path("ink").asInt(-1);
        JsonNode wi = root.path("winInk");
        winInkByRank = ints(wi.path("byRank"));
        winInkBoss = wi.path("boss").asInt(-1);
        if (winInkBoss < 0 || winInkByRank.length == 0 || java.util.Arrays.stream(winInkByRank).anyMatch(v -> v < 0)) throw bad("winInk 가 이상해요");
        bonusCardChance = bn.path("cardChance").asDouble(-1);
        bonusTiers = new ArrayList<>();
        for (JsonNode t : bn.path("cardTiers")) bonusTiers.add(StickerTier.valueOf(t.asText()));
        if (bonusChance < 0 || bonusChance > 1 || bonusFromHour < 0 || bonusToHour > 24 || bonusFromHour >= bonusToHour || bonusInk < 0 || bonusCardChance < 0 || bonusCardChance > 1 || bonusTiers.isEmpty())
            throw bad("bonus 가 이상해요");
        foeGrownAt = ints(root.path("foeGrownAt"));
        if (foeGrownAt.length != 2 || foeGrownAt[0] > foeGrownAt[1]) throw bad("foeGrownAt 은 [스케치, 완성작] 두 칸이어야 해요");
        plus = new EnumMap<>(StickerTier.class);
        for (StickerTier t : TIERS) {
            int v = root.path("plus").path(t.name()).asInt(0);
            if (v <= 0) throw bad("plus 에 등급 " + t + " 이 없어요");
            plus.put(t, v);
        }
        foeMul = root.path("foeMul").asDouble(-1);
        if (foeMul <= 0) throw bad("foeMul 이 이상해요");
        firstCards = cards(root.path("firstCards"), "firstCards");
        firstCount = positive(root, "firstCount");
        maxCards = positive(root, "maxCards");
        offer = positive(root, "offer");
        if (firstCount > firstCards.size() || firstCount > maxCards) throw bad("firstCount 가 너무 커요");
        tierOdds = odds(root.path("tierOdds"));
        luckShift = odds(root.path("luckShift"));
        if (Math.abs(tierOdds.values().stream().mapToDouble(Double::doubleValue).sum() - 1) > 1e-6) throw bad("tierOdds 의 합이 1이 아니에요");
        starterBody = new LinkedHashMap<>();
        root.path("starterBody").fields().forEachRemaining(e -> {
            if (!StickerCatalog.BODIES.contains(e.getValue().asText())) throw bad("모르는 몸: " + e.getValue().asText());
            starterBody.put(e.getKey(), e.getValue().asText());
        });
        ranks = new ArrayList<>();
        root.path("ranks").forEach(r -> ranks.add(r.asText()));
        if (ranks.isEmpty()) throw bad("ranks 가 비었어요");
        foeMaxCards = positive(root, "foeMaxCards");
        depts = new ArrayList<>();
        for (JsonNode d : root.path("depts")) {
            JsonNode s = d.path("skill");
            List<String> colors = new ArrayList<>();
            s.path("colors").forEach(c -> colors.add(c.asText()));
            String pace = d.path("pace").asText();
            if (!PACES.contains(pace)) throw bad("모르는 pace: " + pace);
            if (d.path("id").asText().isBlank() || d.path("name").asText().isBlank() || s.path("template").asText().isBlank() || s.path("name").asText().isBlank() || colors.size() != 3)
                throw bad("부서 칸이 비었어요: " + d.path("id").asText());
            depts.add(new Dept(d.path("id").asText(), d.path("name").asText(), pace, cards(d.path("cards"), "depts.cards"),
                    new BattleSkill(s.path("template").asText(), s.path("name").asText(), List.copyOf(colors), s.path("particle").asText())));
        }
        if (depts.isEmpty()) throw bad("depts 가 비었어요");
        starBase = root.path("stars").path("base").asInt(0);
        starPerWin = root.path("stars").path("perWin").asInt(0);
        starAdult = root.path("stars").path("adult").asInt(0);
        passives = new LinkedHashMap<>();
        Map<String, String> last = new LinkedHashMap<>();
        for (JsonNode p : root.path("passives")) {
            String id = p.path("id").asText(), branch = p.path("branch").asText();
            int[] costs = ints(p.path("costs"));
            if (id.isBlank() || branch.isBlank() || costs.length == 0 || passives.containsKey(id)) throw bad("패시브 칸이 이상해요: " + id);
            for (int c : costs) if (c <= 0) throw bad("패시브 값은 1 이상이어야 해요: " + id);
            passives.put(id, new Passive(id, branch, java.util.Arrays.stream(costs).boxed().toList(), last.get(branch)));
            last.put(branch, id);
        }
        JsonNode pv = root.path("passiveValue");
        toughMs = pv.path("toughMs").asInt(0);
        vigorPct = pv.path("vigorPct").asInt(0);
        quickTaps = pv.path("quickTaps").asInt(0);
        latePct = pv.path("latePct").asInt(0);
        quests = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (JsonNode q : root.path("quests")) {
            Quest quest = new Quest(q.path("id").asText(), q.path("name").asText(), q.path("metric").asText(), q.path("arg").asInt(0), q.path("goal").asInt(0), q.path("ink").asInt(-1));
            if (quest.id().isBlank() || quest.name().isBlank() || !METRICS.contains(quest.metric()) || quest.goal() <= 0 || quest.ink() < 0 || !seen.add(quest.id()))
                throw bad("퀘스트 칸이 이상해요: " + quest.id());
            quests.add(quest);
        }
    }

    private static IllegalStateException bad(String why) {
        return new IllegalStateException("침공 규칙 표: " + why);
    }

    private static int positive(JsonNode root, String key) {
        int v = root.path(key).asInt(0);
        if (v <= 0) throw bad(key + " 는 1 이상이어야 해요");
        return v;
    }

    private static int[] ints(JsonNode a) {
        int[] out = new int[a.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = a.get(i).asInt(-1);
            if (out[i] < 0) throw bad("음수가 있어요");
        }
        return out;
    }

    private List<String> cards(JsonNode a, String where) {
        List<String> out = new ArrayList<>();
        for (JsonNode c : a) {
            if (catalog.sticker(c.asText()).isEmpty()) throw bad(where + " 에 모르는 카드: " + c.asText());
            out.add(c.asText());
        }
        if (out.isEmpty()) throw bad(where + " 가 비었어요");
        return List.copyOf(out);
    }

    private static Map<StickerTier, Double> odds(JsonNode o) {
        Map<StickerTier, Double> m = new EnumMap<>(StickerTier.class);
        for (StickerTier t : TIERS) m.put(t, o.path(t.name()).asDouble(0));
        return m;
    }

    // ── 때 ──

    public int soonSeconds() { return soonSeconds; }
    public int postponeSeconds() { return postponeSeconds; }
    public int fightGraceSeconds() { return fightGraceSeconds; }

    /** 기술 싸움(차례마다 고르는 판)을 끝내지 않고 둘 수 있는 시간 */
    public int manualGraceSeconds() { return manualGraceSeconds; }
    public int maxCards() { return maxCards; }
    public List<Dept> depts() { return depts; }
    public List<Quest> quests() { return quests; }
    public Map<String, Passive> passives() { return passives; }

    public PassiveRule passiveRule() {
        Map<String, List<Integer>> costs = new LinkedHashMap<>();
        passives.values().forEach(p -> costs.put(p.id(), p.costs()));
        return new PassiveRule(costs, toughMs, vigorPct, quickTaps, latePct, firstCount);
    }

    /**
     * 다음 침공 시각. 하루에 한 번, dailyAt 에 온다: 지금부터 soonSeconds 넘게 남은 가장 가까운 dailyAt
     * (7시 50분에 막 깨어난 끄적이에게 10분 뒤에 쳐들어오지 않게: 그런 날은 내일 온다).
     * intervalSeconds 가 0 보다 크면 그만큼 뒤에 온다 (로컬 · 테스트에서 짧게 돌려 볼 때. 밤에 걸리면 아침으로 민다)
     */
    public LocalDateTime nextInvasion(LocalDateTime now, int intervalSeconds) {
        if (intervalSeconds > 0) return afterQuiet(now.plusSeconds(intervalSeconds));
        LocalDateTime at = now.toLocalDate().atTime(dailyAt);
        return at.isAfter(now.plusSeconds(soonSeconds)) ? at : at.plusDays(1);
    }

    /** 덤 침공이 그날 오는 시각 (안 오는 날은 null). 같은 사람 · 같은 날이면 같은 답 */
    public LocalDateTime bonusAt(long userId, LocalDate day, Map<String, Integer> passiveLevels) {
        Random r = new Random(mix(userId, day.toEpochDay(), 4242, 0));
        if (r.nextDouble() >= bonusChance + bonusChancePerLate * level(passiveLevels, "late")) return null;
        return day.atTime(bonusFromHour, 0).plusMinutes(r.nextInt((bonusToHour - bonusFromHour) * 60));
    }

    /** 덤 침공에 오는 부서 (그날의 것) */
    public Dept bonusDept(long userId, LocalDate day) {
        return depts.get(new Random(mix(userId, day.toEpochDay(), 4243, 0)).nextInt(depts.size()));
    }

    public int bonusInk() { return bonusInk; }

    /** 기술 싸움으로 이번 침공을 지켜 내면 받는 검은 잉크 (지켜 낸 횟수로 직급을 본다. 표보다 직급이 많으면 마지막 값) */
    public int winInk(int wins) {
        if (isBoss(wins)) return winInkBoss;
        return winInkByRank[Math.min(winInkByRank.length - 1, rankAt(wins))];
    }

    /**
     * 덤 침공을 이겼을 때 고를 높은 등급 카드 (없으면 빈 목록: 이번에는 잉크만). cardChance 로 열리고, 높은 등급에서만 뽑는다. 몸에 맞고 안 가진 것만
     */
    public List<String> bonusOffer(long seed, String starterId, List<String> owned, Map<String, Integer> passiveLevels) {
        Random r = new Random(mix(seed, 909, 0, 0));
        if (r.nextDouble() >= bonusCardChance) return List.of();
        String body = starterBody.get(starterId);
        List<String> pool = new ArrayList<>();
        for (StickerCatalog.Sticker s : catalog.stickers()) {
            if (bonusTiers.contains(s.tier()) && !owned.contains(s.id()) && (s.body() == null || s.body().equals(body))) pool.add(s.id());
        }
        Collections.shuffle(pool, r);
        return List.copyOf(pool.subList(0, Math.min(offer + level(passiveLevels, "wide"), pool.size())));
    }

    /** 악당의 기본 숫자: 지켜 낼수록 세지고, 갈수록 가파르다 */
    public int foeBase(int wins) {
        int w = Math.max(0, wins);
        return foeStart + (int) Math.round(foePerWin * w + foeAccel * w * w);
    }

    /**
     * 밤에는 침공이 오지 않는다 (2026-12-03 주인과 정함). 끄적이를 재운 시간이 아니라 사람이 자는 시각이 기준이다:
     * 재운 동안 안 오게 하면 계속 재워 두고 침공을 피할 수 있다. 밤에 걸린 시각은 아침으로 민다 (한국 시각)
     */
    public LocalDateTime afterQuiet(LocalDateTime at) {
        int h = at.getHour();
        if (h < quietFrom && h >= quietTo) return at;
        LocalDateTime wake = at.toLocalDate().atTime(quietTo, 0);
        return h >= quietFrom ? wake.plusDays(1) : wake;
    }

    // ── 악당 ──

    /**
     * 직급의 자리 (0 인턴 … 마지막 사장). 하루에 한 명씩, 직급 차례로 부서 셋이 한 번씩 온다
     * (2026-12-11 주인: "인턴 순서대로 나오고 그다음 직급 순서대로 나오는 게 좋겠다"): 수거부 · 영업부 · 연구소 인턴, 사원 셋 … 이사 셋(21명), 22번째에 사장.
     * 악당 모습은 직급을 따르니 부서가 바뀌어도 다시 낙서로 돌아가지 않는다. 세기는 지켜 낸 횟수로 계속 오른다
     */
    public int rankAt(int wins) {
        return wins >= bossAt() ? ranks.size() - 1 : Math.max(0, wins) / depts.size();
    }

    /** 한 부서에서 오는 사람 수 (인턴 … 사장 바로 아래) */
    private int perDept() {
        return ranks.size() - 1;
    }

    public String rank(int wins) {
        return ranks.get(rankAt(wins));
    }

    /** 사장이 오는 때 (지켜 낸 횟수): 부서마다 인턴 … 이사가 다 온 뒤 */
    public int bossAt() {
        return perDept() * depts.size();
    }

    /** 이번 침공에 사장이 온다 */
    public boolean isBoss(int wins) {
        return wins >= bossAt();
    }

    /** 악당이 서는 모습 (0 낙서 · 1 스케치 · 2 완성작): 직급으로 정한다 (인턴 낙서 · 사원 · 대리 스케치 · 과장부터 완성작) */
    public int foeStage(int wins) {
        int r = rankAt(wins);
        return r >= foeGrownAt[1] ? 2 : r >= foeGrownAt[0] ? 1 : 0;
    }

    /** 이번 침공의 부서: 직급마다 표의 차례(수거부 → 영업부 → 연구소)로 한 번씩. 사장 뒤로는 마지막 부서 (사장전은 deptId "boss" 로 따로 선다) */
    public Dept dept(long userId, int runs, int wins) {
        return wins >= bossAt() ? depts.get(depts.size() - 1) : depts.get(Math.max(0, wins) % depts.size());
    }

    public Dept dept(String id) {
        return depts.stream().filter(d -> d.id().equals(id)).findFirst().orElse(depts.get(0));
    }

    static long mix(long a, long b, long c, long d) {
        long x = a * 0x9E3779B97F4A7C15L + b;
        x = (x ^ (x >>> 29)) * 0xBF58476D1CE4E5B9L + c;
        x = (x ^ (x >>> 32)) * 0x94D049BB133111EBL + d;
        return x ^ (x >>> 31);
    }

    // ── 카드 ──

    /** 내 응원카드: 등급의 숫자에 성질의 배수를 곱한다 */
    public Card card(String id) {
        StickerCatalog.Sticker s = catalog.sticker(id).orElseThrow(() -> bad("모르는 카드: " + id));
        Kind k = kindOf.get(id);
        int base = plus.get(s.tier()), p = (int) Math.round(base * k.mul());
        int behind = k.behindMul() > 0 ? Math.max(p, (int) Math.round(base * k.behindMul())) : p;
        return new Card(s.id(), s.name(), p, GRADE.get(s.tier()), k.id(), behind, k.weight());
    }

    /** 침공이 아는 응원카드인가 (카드 표에 있고 성질이 정해져 있다) */
    public boolean knows(String id) {
        return id != null && kindOf.containsKey(id) && catalog.sticker(id).isPresent();
    }

    /** 카드의 세기: 터질 때 더할 수 있는 가장 큰 숫자 (역전 카드는 밀릴 때의 숫자. 침공이 길어질수록 늘 밀린 채로 터진다) */
    public int strength(String id) {
        Card c = card(id);
        return Math.max(c.plus(), c.behind());
    }

    /** 가진 카드 가운데 가장 약한 것: 세기가 가장 작은 카드 (같으면 먼저 가진 것). 빈 목록이면 null */
    public String weakest(List<String> cards) {
        String out = null;
        for (String c : cards) if (out == null || strength(c) < strength(out)) out = c;
        return out;
    }

    /** 그 카드의 성질 (fast · turn · heavy) */
    public String kind(String id) {
        Kind k = kindOf.get(id);
        if (k == null) throw bad("모르는 카드: " + id);
        return k.id();
    }

    /** 악당이 쓰는 카드의 숫자: 등급의 숫자 × foeMul (성질은 보지 않는다) */
    private int foePlus(StickerCatalog.Sticker s) {
        return (int) Math.round(plus.get(s.tier()) * foeMul);
    }

    /** 처음 가진 카드: 앞의 firstCount 장 + 패시브 '준비물' 단계만큼 */
    public List<String> firstCards(Map<String, Integer> passiveLevels) {
        return firstCards.subList(0, Math.min(firstCards.size(), firstCount + level(passiveLevels, "kit")));
    }

    /**
     * 지켜 낸 뒤 고를 카드: 등급을 하나 굴리고, 성질마다(빠름 · 역전 · 마무리) 그 등급에서 한 장씩 뽑는다 (그 등급에 없으면 가까운 등급에서).
     * 숫자가 같은 세 장이 아니라 성질이 다른 세 장이라, 고를 까닭이 있다. 몸에 맞고 안 가진 것만. 더 고를 수 있으면(넓은 눈) 남은 것에서 채운다.
     * 같은 seed 면 같은 카드가 나온다 (고르기 전에 다시 들어와도 같은 세 장)
     */
    public List<String> offer(long seed, String starterId, List<String> owned, Map<String, Integer> passiveLevels) {
        Random r = new Random(mix(seed, 303, 0, 0)); // 이웃한 씨앗(판 번호가 하나 다른 것)끼리 첫 숫자가 닮지 않게 섞는다
        String body = starterBody.get(starterId);
        int luck = level(passiveLevels, "luck");
        double x = r.nextDouble();
        StickerTier rolled = TIERS[0];
        for (StickerTier t : TIERS) {
            x -= tierOdds.get(t) + luckShift.get(t) * luck;
            rolled = t;
            if (x < 0) break;
        }
        final int at = rolled.ordinal();
        List<StickerTier> near = new ArrayList<>(List.of(TIERS));
        near.sort(Comparator.comparingInt(t -> Math.abs(t.ordinal() - at))); // 같은 거리면 낮은 등급부터 (정렬이 차례를 지킨다)
        List<String> out = new ArrayList<>(), rest = new ArrayList<>();
        Set<String> kindsLeft = new HashSet<>(KINDS);
        for (StickerTier t : near) {
            List<String> pool = new ArrayList<>();
            for (StickerCatalog.Sticker s : catalog.stickers()) {
                if (s.tier() == t && !owned.contains(s.id()) && (s.body() == null || s.body().equals(body))) pool.add(s.id());
            }
            Collections.shuffle(pool, r);
            for (String id : pool) {
                if (kindsLeft.remove(kindOf.get(id).id())) out.add(id);
                else rest.add(id);
            }
        }
        out.sort(Comparator.comparingInt(id -> KINDS.indexOf(kindOf.get(id).id()))); // 화면에는 늘 빠름 · 역전 · 마무리 차례로
        int n = offer + level(passiveLevels, "wide");
        out.addAll(rest);
        return List.copyOf(out.subList(0, Math.min(n, out.size())));
    }

    // ── 패시브 ──

    /** 그 패시브의 단계 (모르는 것 · 넘친 값은 깎는다) */
    public int level(Map<String, Integer> levels, String id) {
        Passive p = passives.get(id);
        if (p == null || levels == null) return 0;
        return Math.max(0, Math.min(p.costs().size(), levels.getOrDefault(id, 0)));
    }

    /** 다음 단계에 드는 별 (다 배웠거나 모르는 것이면 null) */
    public Integer nextCost(Map<String, Integer> levels, String id) {
        Passive p = passives.get(id);
        if (p == null) return null;
        int lv = level(levels, id);
        return lv >= p.costs().size() ? null : p.costs().get(lv);
    }

    /** 배울 수 있나: 다 배우지 않았고, 앞 노드를 한 단계라도 배웠고, 별이 넉넉하다 */
    public boolean canLearn(Map<String, Integer> levels, int stars, String id) {
        Integer cost = nextCost(levels, id);
        if (cost == null) return false;
        String before = passives.get(id).before();
        return (before == null || level(levels, before) > 0) && stars >= cost;
    }

    /** 지금까지 쓴 별 (되돌리면 이만큼 돌아온다) */
    public int spentStars(Map<String, Integer> levels) {
        int n = 0;
        for (Passive p : passives.values()) for (int i = 0; i < level(levels, p.id()); i++) n += p.costs().get(i);
        return n;
    }

    /** 잡혀갈 때 받는 별 */
    public int stars(int wins, int stage, Map<String, Integer> passiveLevels) {
        return starBase + starPerWin * wins + (stage >= 2 ? starAdult : 0) + level(passiveLevels, "star");
    }

    // ── 판 ──

    /** 내 기본 숫자: 단계의 숫자(패시브 '기운' 포함) + 소화한 양 × digestRate. 아프면 sickMul 을 곱한다 */
    public Power power(int stage, int digested, boolean sick, Map<String, Integer> passiveLevels) {
        int st = Math.max(0, Math.min(2, stage));
        int stageBase = (int) Math.round(myBase[st] * (1 + level(passiveLevels, "vigor") * vigorPct / 100.0));
        int digestPlus = (int) Math.floor(Math.max(0, digested) * digestRate);
        int full = stageBase + digestPlus;
        return new Power(stageBase, digestPlus, full, sick ? (int) Math.round(full * sickMul) : full, sick);
    }

    /** 맞붙을 판을 짠다 (소화한 것 없이 건강한 끄적이로) */
    public Fight fight(Dept dept, int stage, int wins, List<String> owned, Map<String, Integer> passiveLevels) {
        return fight(dept, stage, wins, owned, passiveLevels, 0, false);
    }

    /** 맞붙을 판을 짠다. owned: 가진 카드. stage: 내 단계 (0 ~ 2). digested: 소화한 양. sick: 아프다(낫는 중 포함) */
    public Fight fight(Dept dept, int stage, int wins, List<String> owned, Map<String, Integer> passiveLevels, int digested, boolean sick) {
        int st = Math.max(0, Math.min(2, stage));
        Power power = power(st, digested, sick, passiveLevels);
        int window = windowMs + level(passiveLevels, "tough") * toughMs;
        int foeCount = Math.max(0, Math.min(Math.min(foeMaxCards, dept.cards().size()), 1 + wins) - level(passiveLevels, "weak"));
        List<FoeCard> foe = new ArrayList<>();
        for (int i = 0; i < foeCount; i++) {
            StickerCatalog.Sticker c = catalog.sticker(dept.cards().get(i)).orElseThrow();
            foe.add(new FoeCard(c.id(), c.name(), foePlus(c), foeAt(dept.pace(), i, foeCount, window)));
        }
        List<Card> mine = new ArrayList<>(owned.stream().map(this::card).toList());
        // 성질 차례로 터진다 (빠름 → 역전 → 마무리), 같은 성질은 작은 숫자부터 (같은 숫자는 가진 차례)
        mine.sort(Comparator.comparingInt((Card c) -> KINDS.indexOf(c.kind())).thenComparingInt(Card::plus));
        int weight = mine.stream().mapToInt(Card::weight).sum();
        int taps = (int) Math.round(tapsBase + tapsPerWeight * weight) - level(passiveLevels, "quick") * quickTaps;
        return new Fight(dept.id(), st, foeStage(wins), power.base(), foeBase(wins),
                List.copyOf(mine), List.copyOf(foe), window, Math.max(5, taps), power.full(), power.sick(),
                acts(mine, foeCount, dept.pace(), level(passiveLevels, "tough") * toughMs, level(passiveLevels, "quick") * quickTaps));
    }

    /**
     * 카드를 합으로 나눈다 (프론트 cheer.ts 의 makeActs): 빠름은 첫 합, 역전은 둘째 합, 마무리는 셋째 합. 악당의 카드는 버릇대로
     * (early 앞의 두 합 · late 뒤의 두 합 · 그 밖 고르게). 내 카드도 악당 카드도 없는 합은 뺀다: 카드가 적은 판은 합도 적다. 마지막 합의 이름이 결판.
     * moreMs · fewerTaps: 패시브(긴 응원 · 빠른 손)가 합마다 늘려 주는 시간 · 줄여 주는 연타 (연타는 그 합의 카드 수 밑으로는 줄지 않는다)
     */
    List<Act> acts(List<Card> cards, int foeCount, String pace, int moreMs, int fewerTaps) {
        List<Act> out = new ArrayList<>();
        for (int a = 0; a < 3; a++) {
            List<Integer> mine = new ArrayList<>(), foe = new ArrayList<>();
            int weight = 0;
            for (int i = 0; i < cards.size(); i++) {
                String kind = cards.get(i).kind();
                int at = "heavy".equals(kind) ? 2 : "turn".equals(kind) ? 1 : 0;
                if (at == a) { mine.add(i); weight += Math.max(1, cards.get(i).weight()); }
            }
            for (int i = 0; i < foeCount; i++) if (foeActOf(pace, i, foeCount) == a) foe.add(i);
            if (mine.isEmpty() && foe.isEmpty()) continue;
            int window = mine.isEmpty() ? 0 : Math.min(actWindowCap, actWindowBase + actWindowPerCard * mine.size()) + moreMs;
            int taps = mine.isEmpty() ? 0 : Math.max(mine.size(), (int) Math.round(actTapsBase + actTapsPerWeight * weight) - fewerTaps);
            out.add(new Act("", List.copyOf(mine), List.copyOf(foe), window, taps));
        }
        List<Act> named = new ArrayList<>();
        for (int i = 0; i < out.size(); i++) {
            Act a = out.get(i);
            named.add(new Act(i == out.size() - 1 ? "결판" : (i + 1) + "합", a.mine(), a.foe(), a.windowMs(), a.fullTaps()));
        }
        return List.copyOf(named);
    }

    /** 악당의 i 번째(0부터) 카드가 몇째 합(0 ~ 2)에 나오나 */
    static int foeActOf(String pace, int i, int n) {
        int at = switch (pace) {
            case "early" -> i * 2 / n;
            case "late" -> 1 + i * 2 / n;
            default -> i * 3 / n;
        };
        return Math.min(2, at);
    }

    /** 악당이 i 번째(0부터) 카드를 쓰는 때 (응원 시간 안의 ms): 버릇에 따라 초반 · 막판 · 고르게 */
    static int foeAt(String pace, int i, int n, int windowMs) {
        double k = (i + 1) / (double) (n + 1);
        double at = switch (pace) {
            case "early" -> 0.08 + 0.42 * k;
            case "late" -> 0.5 + 0.42 * k;
            default -> 0.08 + 0.84 * k;
        };
        return (int) Math.round(windowMs * at);
    }

    /** 카드마다 터지는 데 드는 연타 수 (쌓인 값): 게이지(fullTaps)를 카드의 무게대로 나눈다. 마지막 카드는 fullTaps 에서 터진다 */
    public static int[] thresholds(List<Card> cards, int fullTaps) {
        int sum = 0, cum = 0, full = Math.max(1, fullTaps);
        for (Card c : cards) sum += Math.max(1, c.weight());
        int[] out = new int[cards.size()];
        for (int i = 0; i < out.length; i++) {
            cum += Math.max(1, cards.get(i).weight());
            out[i] = (full * cum + sum - 1) / sum; // 올림
        }
        return out;
    }

    /** 그만큼 두드렸을 때 터진 내 카드 수 */
    public static int burstCount(int taps, List<Card> cards, int fullTaps) {
        int n = 0;
        for (int t : thresholds(cards, fullTaps)) if (t <= taps) n++;
        return n;
    }

    /** 사람이 낼 수 있는 가장 많은 연타: 응원 시간과, 판이 시작된 뒤 흐른 시간(elapsedMs) 가운데 짧은 쪽으로 잰다 */
    public int tapCap(Fight f, long elapsedMs) {
        long ms = Math.max(0, Math.min(f.windowMs(), elapsedMs));
        return (int) Math.ceil(ms / 1000.0 * maxTapsPerSec);
    }

    /** 그 합에서 사람이 낼 수 있는 가장 많은 연타 */
    public int actTapCap(Act act) {
        return (int) Math.ceil(act.windowMs() / 1000.0 * maxTapsPerSec);
    }

    /**
     * 합으로 나눈 판에서 앱이 알려 준 합마다의 연타 수를 사람이 낼 수 있는 만큼으로 깎는다: 합마다 그 합의 응원 시간만큼,
     * 그리고 모두 합쳐서 판이 시작된 뒤 흐른 시간(elapsedMs)만큼 (넘치면 뒤의 합부터 깎는다)
     */
    public List<Integer> capActTaps(Fight f, List<Integer> tapsByAct, long elapsedMs) {
        List<Integer> out = new ArrayList<>();
        long total = 0, window = 0;
        for (int a = 0; a < f.acts().size(); a++) {
            Integer t = tapsByAct != null && a < tapsByAct.size() ? tapsByAct.get(a) : null;
            int v = Math.max(0, Math.min(actTapCap(f.acts().get(a)), t == null ? 0 : t));
            out.add(v);
            total += v;
            window += f.acts().get(a).windowMs();
        }
        long cap = (long) Math.ceil(Math.max(0, Math.min(window, elapsedMs)) / 1000.0 * maxTapsPerSec);
        for (int a = out.size() - 1; a >= 0 && total > cap; a--) {
            int cut = (int) Math.min(out.get(a), total - cap);
            out.set(a, out.get(a) - cut);
            total -= cut;
        }
        return out;
    }

    /**
     * 합으로 나눈 판의 끝 (프론트 cheer.ts 의 actsResult): 합마다 악당이 먼저 카드를 쓰고, 나는 그 합에서 두드린 만큼(tapsByAct) 그 합의 카드를 터뜨린다.
     * 역전 카드는 그 합에서 악당이 카드를 쓴 뒤의 숫자와 견준다 (터진 때를 재지 않는다). 같으면 지켜 낸 것
     */
    public static Result actsResult(Fight f, List<Integer> tapsByAct) {
        int mine = f.myBase(), foe = f.foeBase(), burst = 0;
        for (int a = 0; a < f.acts().size(); a++) {
            Act act = f.acts().get(a);
            for (int i : act.foe()) if (i < f.foeCards().size()) foe += f.foeCards().get(i).plus();
            List<Card> cards = new ArrayList<>();
            for (int i : act.mine()) cards.add(f.cards().get(i));
            int[] need = thresholds(cards, act.fullTaps());
            int taps = tapsByAct != null && a < tapsByAct.size() && tapsByAct.get(a) != null ? Math.max(0, tapsByAct.get(a)) : 0;
            for (int n = 0; n < cards.size(); n++) {
                if (need[n] > taps) continue;
                Card c = cards.get(n);
                mine += c.behind() > c.plus() && mine < foe ? c.behind() : c.plus();
                burst++;
            }
        }
        return new Result(burst, mine, foe, mine >= foe);
    }

    /** 판의 끝 (카드가 터진 때를 모른다: 역전 카드는 밀릴 때의 숫자를 못 받는다) */
    public static Result result(Fight f, int taps) {
        return result(f, taps, null, 0);
    }

    /** 판의 끝. burstAt: 내 카드가 터진 때 (응원 시간이 시작된 뒤의 ms, 터진 차례대로). 앱이 알려 준 것을 사람이 낼 수 있는 빠르기로 걸러 쓴다 */
    public Result result(Fight f, int taps, List<Integer> burstAt) {
        return result(f, taps, burstAt, maxTapsPerSec);
    }

    /**
     * 판의 끝: 악당은 카드를 다 썼고, 나는 두드린 만큼 터뜨렸다. 같으면 지켜 낸 것.
     * 역전 카드는 터진 그때 내 기세가 악당(그때까지 쓴 카드만)보다 낮으면 behind 를 더한다. 터진 때가 없거나 말이 안 되면(순서가 거꾸로 · 응원 시간 밖 ·
     * 사람이 낼 수 없는 빠르기) 그 카드는 plus 만 더한다
     */
    static Result result(Fight f, int taps, List<Integer> burstAt, int maxTapsPerSec) {
        int[] need = thresholds(f.cards(), f.fullTaps());
        int burst = 0;
        while (burst < need.length && need[burst] <= taps) burst++;
        int mine = f.myBase(), last = 0;
        for (int i = 0; i < burst; i++) {
            Card c = f.cards().get(i);
            Integer at = burstAt != null && i < burstAt.size() ? burstAt.get(i) : null;
            boolean timed = at != null && maxTapsPerSec > 0 && at >= last && at <= f.windowMs() && (long) at * maxTapsPerSec >= (need[i] - 1) * 1000L;
            if (timed) last = at;
            int gain = c.plus();
            if (timed && c.behind() > c.plus()) {
                int foeNow = f.foeBase();
                for (FoeCard x : f.foeCards()) if (x.at() <= at) foeNow += x.plus();
                if (mine < foeNow) gain = c.behind();
            }
            mine += gain;
        }
        int foe = f.foeBase();
        for (FoeCard c : f.foeCards()) foe += c.plus();
        return new Result(burst, mine, foe, mine >= foe);
    }
}
