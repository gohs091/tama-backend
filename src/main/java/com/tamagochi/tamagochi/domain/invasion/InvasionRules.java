package com.tamagochi.tamagochi.domain.invasion;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tamagochi.tamagochi.domain.battle.BattleSkill;
import com.tamagochi.tamagochi.domain.sticker.StickerCatalog;
import com.tamagochi.tamagochi.domain.sticker.StickerTier;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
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

public final class InvasionRules {

    static final String RESOURCE = "/invasion/invasion-rules.json";
    private static final StickerTier[] TIERS = StickerTier.values();
    private static final Set<String> PACES = Set.of("early", "even", "late");
    private static final Set<String> METRICS = Set.of("total", "bestCards", "bestStreak", "stage", "perfect", "learned");
    private static final Map<StickerTier, String> GRADE = Map.of(StickerTier.BASIC, "c", StickerTier.STAR, "u", StickerTier.SHINY, "r", StickerTier.RAINBOW, "sr");

    public record Dept(String id, String name, String pace, List<String> cards, BattleSkill skill) {}

    public record Passive(String id, String branch, List<Integer> costs, String before) {}

    public record Quest(String id, String name, String metric, int arg, int goal, int ink) {}

    public record Card(String id, String name, int plus, String grade, String kind, int behind, int weight) {}

    public record Kind(String id, double mul, double behindMul, int weight) {}

    public static final List<String> KINDS = List.of("fast", "turn", "heavy");

    public record FoeCard(String id, String name, int plus, int at) {}

    public record Fight(String deptId, int stage, int foeStage, int myBase, int foeBase, List<Card> cards, List<FoeCard> foeCards, int windowMs, int fullTaps,
                        int fullBase, boolean sick, List<Act> acts) {}

    public record Act(String name, List<Integer> mine, List<Integer> foe, int windowMs, int fullTaps) {}

    public record Power(int stageBase, int digestPlus, int full, int base, boolean sick) {}

    public record PassiveRule(Map<String, List<Integer>> costs, int toughMs, int vigorPct, int quickTaps, int latePct, int firstCount) {}

    public record Result(int burst, int myPow, int foePow, boolean won) {}

    private final StickerCatalog catalog;
    private final LocalTime dailyAt;
    private final int soonSeconds, postponeSeconds, quietFrom, quietTo, fightGraceSeconds, manualGraceSeconds;
    private final double foeAccel, bonusChance, bonusChancePerLate, bonusCardChance;
    private final int bonusFromHour, bonusToHour, bonusInk;
    private final int[] winInkByRank;
    private final int winInkBoss;
    private final BigDecimal cornerStealRate;
    private final int cornerItemPrice, cornerItemMax;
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
        JsonNode corner = root.path("corner");
        cornerStealRate = corner.path("stealRate").decimalValue();
        if (cornerStealRate.signum() <= 0 || cornerStealRate.compareTo(BigDecimal.ONE) > 0) throw bad("corner.stealRate 는 0 보다 크고 1 이하여야 해요");
        cornerItemPrice = positive(corner, "itemPrice");
        cornerItemMax = positive(corner, "itemMax");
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

    public int soonSeconds() { return soonSeconds; }
    public int postponeSeconds() { return postponeSeconds; }
    public int fightGraceSeconds() { return fightGraceSeconds; }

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

    public LocalDateTime nextInvasion(LocalDateTime now, int intervalSeconds) {
        if (intervalSeconds > 0) return afterQuiet(now.plusSeconds(intervalSeconds));
        LocalDateTime at = now.toLocalDate().atTime(dailyAt);
        return at.isAfter(now.plusSeconds(soonSeconds)) ? at : at.plusDays(1);
    }

    public LocalDateTime bonusAt(long userId, LocalDate day, Map<String, Integer> passiveLevels) {
        Random r = new Random(mix(userId, day.toEpochDay(), 4242, 0));
        if (r.nextDouble() >= bonusChance + bonusChancePerLate * level(passiveLevels, "late")) return null;
        return day.atTime(bonusFromHour, 0).plusMinutes(r.nextInt((bonusToHour - bonusFromHour) * 60));
    }

    public Dept bonusDept(long userId, LocalDate day) {
        return depts.get(new Random(mix(userId, day.toEpochDay(), 4243, 0)).nextInt(depts.size()));
    }

    public int bonusInk() { return bonusInk; }

    public int winInk(int wins) {
        if (isBoss(wins)) return winInkBoss;
        return winInkByRank[Math.min(winInkByRank.length - 1, rankAt(wins))];
    }

    public int cornerSteal(int balance) {
        return cornerStealRate.multiply(BigDecimal.valueOf(balance)).setScale(0, RoundingMode.FLOOR).intValueExact();
    }

    public int cornerItemPrice() { return cornerItemPrice; }

    public int cornerItemMax() { return cornerItemMax; }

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

    public int foeBase(int wins) {
        int w = Math.max(0, wins);
        return foeStart + (int) Math.round(foePerWin * w + foeAccel * w * w);
    }

    public LocalDateTime afterQuiet(LocalDateTime at) {
        int h = at.getHour();
        if (h < quietFrom && h >= quietTo) return at;
        LocalDateTime wake = at.toLocalDate().atTime(quietTo, 0);
        return h >= quietFrom ? wake.plusDays(1) : wake;
    }

    public int rankAt(int wins) {
        return wins >= bossAt() ? ranks.size() - 1 : Math.max(0, wins) / depts.size();
    }

    private int perDept() {
        return ranks.size() - 1;
    }

    public String rank(int wins) {
        return ranks.get(rankAt(wins));
    }

    public int bossAt() {
        return perDept() * depts.size();
    }

    public boolean isBoss(int wins) {
        return wins >= bossAt();
    }

    public int foeStage(int wins) {
        int r = rankAt(wins);
        return r >= foeGrownAt[1] ? 2 : r >= foeGrownAt[0] ? 1 : 0;
    }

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

    public Card card(String id) {
        StickerCatalog.Sticker s = catalog.sticker(id).orElseThrow(() -> bad("모르는 카드: " + id));
        Kind k = kindOf.get(id);
        int base = plus.get(s.tier()), p = (int) Math.round(base * k.mul());
        int behind = k.behindMul() > 0 ? Math.max(p, (int) Math.round(base * k.behindMul())) : p;
        return new Card(s.id(), s.name(), p, GRADE.get(s.tier()), k.id(), behind, k.weight());
    }

    public boolean knows(String id) {
        return id != null && kindOf.containsKey(id) && catalog.sticker(id).isPresent();
    }

    public int strength(String id) {
        Card c = card(id);
        return Math.max(c.plus(), c.behind());
    }

    public String weakest(List<String> cards) {
        String out = null;
        for (String c : cards) if (out == null || strength(c) < strength(out)) out = c;
        return out;
    }

    public String kind(String id) {
        Kind k = kindOf.get(id);
        if (k == null) throw bad("모르는 카드: " + id);
        return k.id();
    }

    private int foePlus(StickerCatalog.Sticker s) {
        return (int) Math.round(plus.get(s.tier()) * foeMul);
    }

    public List<String> firstCards(Map<String, Integer> passiveLevels) {
        return firstCards.subList(0, Math.min(firstCards.size(), firstCount + level(passiveLevels, "kit")));
    }

    public List<String> offer(long seed, String starterId, List<String> owned, Map<String, Integer> passiveLevels) {
        Random r = new Random(mix(seed, 303, 0, 0));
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
        near.sort(Comparator.comparingInt(t -> Math.abs(t.ordinal() - at)));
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
        out.sort(Comparator.comparingInt(id -> KINDS.indexOf(kindOf.get(id).id())));
        int n = offer + level(passiveLevels, "wide");
        out.addAll(rest);
        return List.copyOf(out.subList(0, Math.min(n, out.size())));
    }

    public int level(Map<String, Integer> levels, String id) {
        Passive p = passives.get(id);
        if (p == null || levels == null) return 0;
        return Math.max(0, Math.min(p.costs().size(), levels.getOrDefault(id, 0)));
    }

    public Integer nextCost(Map<String, Integer> levels, String id) {
        Passive p = passives.get(id);
        if (p == null) return null;
        int lv = level(levels, id);
        return lv >= p.costs().size() ? null : p.costs().get(lv);
    }

    public boolean canLearn(Map<String, Integer> levels, int stars, String id) {
        Integer cost = nextCost(levels, id);
        if (cost == null) return false;
        String before = passives.get(id).before();
        return (before == null || level(levels, before) > 0) && stars >= cost;
    }

    public int spentStars(Map<String, Integer> levels) {
        int n = 0;
        for (Passive p : passives.values()) for (int i = 0; i < level(levels, p.id()); i++) n += p.costs().get(i);
        return n;
    }

    public int stars(int wins, int stage, Map<String, Integer> passiveLevels) {
        return starBase + starPerWin * wins + (stage >= 2 ? starAdult : 0) + level(passiveLevels, "star");
    }

    public Power power(int stage, int digested, boolean sick, Map<String, Integer> passiveLevels) {
        int st = Math.max(0, Math.min(2, stage));
        int stageBase = (int) Math.round(myBase[st] * (1 + level(passiveLevels, "vigor") * vigorPct / 100.0));
        int digestPlus = (int) Math.floor(Math.max(0, digested) * digestRate);
        int full = stageBase + digestPlus;
        return new Power(stageBase, digestPlus, full, sick ? (int) Math.round(full * sickMul) : full, sick);
    }

    public Fight fight(Dept dept, int stage, int wins, List<String> owned, Map<String, Integer> passiveLevels) {
        return fight(dept, stage, wins, owned, passiveLevels, 0, false);
    }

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
        mine.sort(Comparator.comparingInt((Card c) -> KINDS.indexOf(c.kind())).thenComparingInt(Card::plus));
        int weight = mine.stream().mapToInt(Card::weight).sum();
        int taps = (int) Math.round(tapsBase + tapsPerWeight * weight) - level(passiveLevels, "quick") * quickTaps;
        return new Fight(dept.id(), st, foeStage(wins), power.base(), foeBase(wins),
                List.copyOf(mine), List.copyOf(foe), window, Math.max(5, taps), power.full(), power.sick(),
                acts(mine, foeCount, dept.pace(), level(passiveLevels, "tough") * toughMs, level(passiveLevels, "quick") * quickTaps));
    }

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

    static int foeActOf(String pace, int i, int n) {
        int at = switch (pace) {
            case "early" -> i * 2 / n;
            case "late" -> 1 + i * 2 / n;
            default -> i * 3 / n;
        };
        return Math.min(2, at);
    }

    static int foeAt(String pace, int i, int n, int windowMs) {
        double k = (i + 1) / (double) (n + 1);
        double at = switch (pace) {
            case "early" -> 0.08 + 0.42 * k;
            case "late" -> 0.5 + 0.42 * k;
            default -> 0.08 + 0.84 * k;
        };
        return (int) Math.round(windowMs * at);
    }

    public static int[] thresholds(List<Card> cards, int fullTaps) {
        int sum = 0, cum = 0, full = Math.max(1, fullTaps);
        for (Card c : cards) sum += Math.max(1, c.weight());
        int[] out = new int[cards.size()];
        for (int i = 0; i < out.length; i++) {
            cum += Math.max(1, cards.get(i).weight());
            out[i] = (full * cum + sum - 1) / sum;
        }
        return out;
    }

    public static int burstCount(int taps, List<Card> cards, int fullTaps) {
        int n = 0;
        for (int t : thresholds(cards, fullTaps)) if (t <= taps) n++;
        return n;
    }

    public int tapCap(Fight f, long elapsedMs) {
        long ms = Math.max(0, Math.min(f.windowMs(), elapsedMs));
        return (int) Math.ceil(ms / 1000.0 * maxTapsPerSec);
    }

    public int actTapCap(Act act) {
        return (int) Math.ceil(act.windowMs() / 1000.0 * maxTapsPerSec);
    }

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

    public static Result result(Fight f, int taps) {
        return result(f, taps, null, 0);
    }

    public Result result(Fight f, int taps, List<Integer> burstAt) {
        return result(f, taps, burstAt, maxTapsPerSec);
    }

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
