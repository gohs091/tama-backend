package com.tamagochi.tamagochi.domain.sticker;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 스티커 34장(resources/duel/stickers.json)과 스티커 봉지 표(resources/duel/sticker-packs.json, 설계 3판).
 * 확률 화면이 보여 주는 표와 실제 뽑기(StickerPackRoller)가 모두 {@link #chance} 하나에서 나온다: 표시와 실제가 어긋날 수 없다.
 * 잉크 · 붉은 잉크 · 봉지 쿠폰 어느 것으로 뜯어도 같은 봉지, 같은 표다(값만 다르다: 뽑기는 값을 모른다).
 *
 * 값은 모두 이 두 파일에 있다. 밑줄(_)로 시작하는 칸은 설명이라 읽지 않는다. 깨진 값은 로딩에서 예외를 던진다.
 * 테스트(StickerCatalogTest)가 지금 파일을 읽어 본다.
 */
public final class StickerCatalog {

    static final String STICKERS = "/duel/stickers.json";
    static final String PACKS = "/duel/sticker-packs.json";

    public static final Set<String> GROUPS = Set.of("pose", "skill", "foe", "power", "heart", "body");
    public static final Set<String> BODIES = Set.of("NONE", "HUMAN", "QUAD", "DINO", "TANK", "LEGLESS", "FLY");
    public static final Set<String> FACTIONS = Set.of("jt", "ns", "me", "ds");

    /** 봉지 값을 내는 것 셋과 표의 칸 이름. 화면에 보이는 순서 */
    private static final Map<String, PackPay> PRICE_KEYS = Map.of("ink", PackPay.INK, "redInk", PackPay.RED_INK, "coupon", PackPay.COUPON);
    public static final List<PackPay> PAY_ORDER = List.of(PackPay.COUPON, PackPay.INK, PackPay.RED_INK);

    /** 스티커 한 장. cost 는 연필심, body 는 몸 전용(없으면 null), faction 은 진영 할인(없으면 null) */
    public record Sticker(String id, String name, String emoji, StickerTier tier, int cost, String group, String body, String faction) {}

    /** 등급의 화면 이름과 그림 (표의 tiers) */
    public record Tier(StickerTier id, String name, String emoji) {}

    /** 천장: after 봉지 동안 tier 가 한 번도 안 나왔으면 다음 봉지의 slot 번째 장(1부터)은 꼭 tier */
    public record Pity(StickerTier tier, int after, int slot) {}

    /**
     * 운이 있는 봉지 하나. contents 는 뽑는 풀(스티커 표의 순서), tierOdds 는 한 장마다의 등급 확률(합 1).
     * price 는 값을 내는 것마다의 한 봉지 값(없는 것은 그것으로 팔지 않는다), inkDailyCap 은 잉크로 하루(한국 날짜)에 뜯을 수 있는 봉지 수
     * (null 이면 상한 없음), multi 는 한 번에 뜯을 수 있는 봉지 수들(예: 1 · 5. 값은 정확히 그 배수)
     */
    public record Pack(String id, String name, String emoji, int size, boolean noRepeat, Map<StickerTier, BigDecimal> tierOdds,
                       Pity pity, Map<PackPay, Integer> price, Integer inkDailyCap, List<Integer> multi, List<Sticker> contents) {
        public boolean contains(String stickerId) {
            return contents.stream().anyMatch(s -> s.id().equals(stickerId));
        }

        /** 이것으로 내는 한 봉지 값 (팔지 않으면 null) */
        public Integer priceOf(PackPay pay) {
            return price.get(pay);
        }
    }

    /** 첫 선물: 스티커와 봉지마다의 쿠폰 (수첩을 처음 열 때 한 번) */
    public record Starter(List<Sticker> stickers, Map<String, Integer> coupons) {}

    /** 겹친 스티커가 되는 별가루(dupe)와 별가루로 바꾸는 값(cost). 등급 넷 모두 */
    public record DustRules(String name, Map<StickerTier, Integer> dupe, Map<StickerTier, Integer> cost) {
        public int dupeOf(StickerTier tier) {
            return dupe.getOrDefault(tier, 0);
        }

        public int costOf(StickerTier tier) {
            return cost.getOrDefault(tier, 0);
        }
    }

    /**
     * 광장 사냥의 덤 (한 마리마다 따로 굴린다): couponChance 로 couponPack 의 쿠폰 한 장(하루 couponDailyCap 장까지),
     * stickerChance 로 stickerFrom 봉지의 한 장씩 확률로 스티커 한 장(하루 stickerDailyCap 장까지). 상한이 0 이면 그 덤은 주지 않는다.
     * 실제로 굴리는지는 설정(tamagotchi.sticker.hunt-enabled, 기본 false)이 정한다: 꺼져 있으면 확률은 0 이다
     */
    public record HuntRules(BigDecimal couponChance, String couponPack, int couponDailyCap,
                            BigDecimal stickerChance, String stickerFrom, int stickerDailyCap) {}

    private final int version;
    private final LocalDate changedAt;
    private final Map<StickerTier, Tier> tiers;
    private final List<Sticker> stickers;
    private final Map<String, Sticker> stickerById;
    private final List<Pack> packs;
    private final Map<String, Pack> packById;
    private final Starter starter;
    private final DustRules dust;
    private final HuntRules hunt;

    private StickerCatalog(int version, LocalDate changedAt, Map<StickerTier, Tier> tiers, List<Sticker> stickers,
                           Map<String, Sticker> stickerById, List<Pack> packs, Map<String, Pack> packById,
                           Starter starter, DustRules dust, HuntRules hunt) {
        this.version = version;
        this.changedAt = changedAt;
        this.tiers = tiers;
        this.stickers = stickers;
        this.stickerById = stickerById;
        this.packs = packs;
        this.packById = packById;
        this.starter = starter;
        this.dust = dust;
        this.hunt = hunt;
    }

    // ── 읽기

    /** 저장소의 두 파일을 읽는다 */
    public static StickerCatalog load() {
        ObjectMapper om = new ObjectMapper();
        return parse(read(om, STICKERS), read(om, PACKS));
    }

    private static JsonNode read(ObjectMapper om, String resource) {
        try (InputStream in = StickerCatalog.class.getResourceAsStream(resource)) {
            if (in == null) throw new IllegalStateException(resource + " 이 없어요");
            return om.readTree(in);
        } catch (IOException e) {
            throw new UncheckedIOException(resource + " 을 읽지 못했어요", e);
        }
    }

    /** load 와 테스트가 같이 쓴다. 깨진 값은 예외를 던진다 */
    public static StickerCatalog parse(JsonNode stickersRoot, JsonNode packsRoot) {
        // 스티커
        requireObject(stickersRoot, "stickers.json");
        requireKnownFields(stickersRoot, Set.of("stickers"), "stickers.json");
        JsonNode list = required(stickersRoot, "stickers", "stickers.json");
        if (!list.isArray() || list.isEmpty()) throw new IllegalStateException("stickers.json 의 stickers 는 비어 있지 않은 배열이어야 해요");
        List<Sticker> stickers = new ArrayList<>();
        Map<String, Sticker> byId = new LinkedHashMap<>();
        for (int i = 0; i < list.size(); i++) {
            Sticker s = sticker(list.get(i), "stickers[" + i + "]");
            if (byId.putIfAbsent(s.id(), s) != null) throw new IllegalStateException("stickers.json 에 같은 id가 두 번 있어요: " + s.id());
            stickers.add(s);
        }

        // 봉지 표
        String where = "sticker-packs.json";
        requireObject(packsRoot, where);
        requireKnownFields(packsRoot, Set.of("version", "changedAt", "tiers", "packs", "starter", "dust", "hunt"), where);
        int version = positiveInt(packsRoot, "version", where);
        LocalDate changedAt;
        try {
            changedAt = LocalDate.parse(text(packsRoot, "changedAt", where));
        } catch (DateTimeParseException e) {
            throw new IllegalStateException(where + " 의 changedAt 은 2026-11-30 꼴이어야 해요");
        }
        Map<StickerTier, Tier> tiers = tierTable(required(packsRoot, "tiers", where), "tiers");

        JsonNode packList = required(packsRoot, "packs", where);
        if (!packList.isArray() || packList.isEmpty()) throw new IllegalStateException(where + " 의 packs 는 비어 있지 않은 배열이어야 해요");
        List<Pack> packs = new ArrayList<>();
        Map<String, Pack> packById = new LinkedHashMap<>();
        for (int i = 0; i < packList.size(); i++) {
            Pack p = pack(packList.get(i), "packs[" + i + "]", stickers, byId);
            if (packById.putIfAbsent(p.id(), p) != null) throw new IllegalStateException(where + " 에 같은 봉지 id가 두 번 있어요: " + p.id());
            packs.add(p);
        }
        Starter starter = starter(required(packsRoot, "starter", where), "starter", byId, packById);
        DustRules dust = dust(required(packsRoot, "dust", where), "dust");
        HuntRules hunt = hunt(required(packsRoot, "hunt", where), "hunt", packById);

        return new StickerCatalog(version, changedAt, Collections.unmodifiableMap(tiers), List.copyOf(stickers),
                Collections.unmodifiableMap(byId), List.copyOf(packs), Collections.unmodifiableMap(packById), starter, dust, hunt);
    }

    // ── 묻기

    public int version() { return version; }
    public LocalDate changedAt() { return changedAt; }
    public List<Sticker> stickers() { return stickers; }
    public List<Pack> packs() { return packs; }
    public Starter starter() { return starter; }
    public DustRules dust() { return dust; }
    public HuntRules hunt() { return hunt; }

    public Tier tier(StickerTier t) {
        return tiers.get(t);
    }

    public Optional<Sticker> sticker(String id) {
        return id == null ? Optional.empty() : Optional.ofNullable(stickerById.get(id.trim()));
    }

    public Optional<Pack> pack(String id) {
        return id == null ? Optional.empty() : Optional.ofNullable(packById.get(id.trim()));
    }

    /** 이 스티커가 들어 있는 봉지들 (표의 순서). 선물에만 있는 스티커는 비었다 */
    public List<Pack> packsContaining(String stickerId) {
        return packs.stream().filter(p -> p.contains(stickerId)).toList();
    }

    public boolean inStarter(String stickerId) {
        return starter.stickers().stream().anyMatch(s -> s.id().equals(stickerId));
    }

    /** 봉지에서 이 등급의 스티커가 몇 장인가 */
    public static int tierCount(Pack pack, StickerTier tier) {
        return (int) pack.contents().stream().filter(s -> s.tier() == tier).count();
    }

    /** 봉지에서 한 장이 이 등급일 확률 (등급 표). 없는 등급이면 0 */
    public static BigDecimal tierChance(Pack pack, StickerTier tier) {
        return pack.tierOdds().getOrDefault(tier, BigDecimal.ZERO);
    }

    /**
     * 봉지의 한 장이 이 스티커일 확률 (한 장씩 확률) = 등급 확률 ÷ 그 등급의 장 수.
     * 화면의 표와 StickerPackRoller 가 모두 이것을 쓴다. 풀에 없으면 0
     */
    public static BigDecimal chance(Pack pack, Sticker sticker) {
        if (!pack.contains(sticker.id())) return BigDecimal.ZERO;
        int n = tierCount(pack, sticker.tier());
        return tierChance(pack, sticker.tier()).divide(BigDecimal.valueOf(n), MathContext.DECIMAL64);
    }

    /** 0 ~ 1 의 확률을 화면 글자로: 0.046 → "4.6%", 0.0115 → "1.15%", 0.4 → "40%" (끝나는 소수는 반올림하지 않는다. 안 끝나면 넷째 자리까지) */
    public static String percent(BigDecimal chance) {
        BigDecimal p = chance.multiply(BigDecimal.valueOf(100));
        if (p.stripTrailingZeros().scale() > 4) p = p.setScale(4, RoundingMode.HALF_UP);
        p = p.stripTrailingZeros();
        if (p.scale() < 0) p = p.setScale(0);
        return p.toPlainString() + "%";
    }

    // ── 한 줄씩

    private static Sticker sticker(JsonNode n, String where) {
        requireObject(n, where);
        requireKnownFields(n, Set.of("id", "name", "emoji", "tier", "cost", "group", "body", "faction"), where);
        String id = text(n, "id", where);
        String name = text(n, "name", where);
        String emoji = text(n, "emoji", where);
        StickerTier tier = tierId(text(n, "tier", where), where);
        int cost = nonNegativeInt(n, "cost", where);
        String group = text(n, "group", where);
        if (!GROUPS.contains(group)) throw new IllegalStateException(where + " 의 group 을 몰라요: " + group);
        String body = optionalText(n, "body", where);
        if (body != null && !BODIES.contains(body)) throw new IllegalStateException(where + " 의 body 를 몰라요: " + body);
        String faction = optionalText(n, "faction", where);
        if (faction != null && !FACTIONS.contains(faction)) throw new IllegalStateException(where + " 의 faction 을 몰라요: " + faction);
        if (id.length() > 40) throw new IllegalStateException(where + " 의 id 는 40자까지예요: " + id);
        return new Sticker(id, name, emoji, tier, cost, group, body, faction);
    }

    private static Map<StickerTier, Tier> tierTable(JsonNode n, String where) {
        if (!n.isArray()) throw new IllegalStateException(where + " 는 배열이어야 해요");
        Map<StickerTier, Tier> out = new EnumMap<>(StickerTier.class);
        for (int i = 0; i < n.size(); i++) {
            JsonNode t = n.get(i);
            String w = where + "[" + i + "]";
            requireObject(t, w);
            requireKnownFields(t, Set.of("id", "name", "emoji"), w);
            StickerTier id = tierId(text(t, "id", w), w);
            if (out.put(id, new Tier(id, text(t, "name", w), text(t, "emoji", w))) != null) throw new IllegalStateException(w + " 같은 등급이 두 번 있어요: " + id);
        }
        if (out.size() != StickerTier.values().length) throw new IllegalStateException(where + " 에 등급 넷(BASIC · STAR · SHINY · RAINBOW)이 다 있어야 해요");
        return out;
    }

    private static Pack pack(JsonNode n, String where, List<Sticker> all, Map<String, Sticker> byId) {
        requireObject(n, where);
        requireKnownFields(n, Set.of("id", "name", "emoji", "kind", "size", "noRepeat", "price", "inkDailyCap", "multi",
                "tierOdds", "stickers", "pity"), where);
        String id = text(n, "id", where);
        if (id.length() > 40) throw new IllegalStateException(where + " 의 id 는 40자까지예요: " + id);
        String name = text(n, "name", where);
        String emoji = n.has("emoji") ? text(n, "emoji", where) : "";
        String kind = text(n, "kind", where);
        if (!"RANDOM".equals(kind)) throw new IllegalStateException(where + " 의 kind 는 RANDOM 만 받아요: " + kind);
        int size = positiveInt(n, "size", where);
        boolean noRepeat = !n.has("noRepeat") || bool(n, "noRepeat", where);
        Map<PackPay, Integer> price = payInts(required(n, "price", where), where + ".price");
        if (price.isEmpty()) throw new IllegalStateException(where + " 의 price 가 비었어요");
        // null 이나 0 이면 상한 없음
        Integer inkDailyCap = n.has("inkDailyCap") && !n.get("inkDailyCap").isNull() ? nonNegativeInt(n, "inkDailyCap", where) : null;
        if (inkDailyCap != null && inkDailyCap == 0) inkDailyCap = null;
        if (inkDailyCap != null && !price.containsKey(PackPay.INK)) throw new IllegalStateException(where + " 의 inkDailyCap 은 잉크 값이 있을 때만 둬요");
        List<Integer> multi = new ArrayList<>();
        if (n.has("multi")) {
            JsonNode m = n.get("multi");
            if (!m.isArray() || m.isEmpty()) throw new IllegalStateException(where + " 의 multi 는 비어 있지 않은 배열이어야 해요");
            for (JsonNode e : m) {
                if (!e.isInt() || e.asInt() < 1 || e.asInt() > 10 || multi.contains(e.asInt())) {
                    throw new IllegalStateException(where + " 의 multi 는 1 ~ 10 의 서로 다른 정수예요");
                }
                multi.add(e.asInt());
            }
        } else {
            multi.add(1);
        }
        if (!multi.contains(1)) throw new IllegalStateException(where + " 의 multi 에 1 이 있어야 해요");

        Map<StickerTier, BigDecimal> odds = tierOdds(required(n, "tierOdds", where), where + ".tierOdds");
        JsonNode lists = required(n, "stickers", where);
        requireObject(lists, where + ".stickers");
        Set<String> listed = new HashSet<>();
        for (Iterator<String> it = lists.fieldNames(); it.hasNext(); ) {
            String k = it.next();
            if (k.startsWith("_")) continue;
            StickerTier t = tierId(k, where + ".stickers");
            if (!odds.containsKey(t)) throw new IllegalStateException(where + ".stickers 에 tierOdds 에 없는 등급이 있어요: " + t);
            JsonNode arr = lists.get(k);
            if (!arr.isArray() || arr.isEmpty()) throw new IllegalStateException(where + ".stickers." + k + " 는 비어 있지 않은 배열이어야 해요");
            for (JsonNode e : arr) {
                Sticker s = e.isTextual() ? byId.get(e.asText()) : null;
                if (s == null) throw new IllegalStateException(where + " 에 없는 스티커가 있어요: " + e);
                if (s.tier() != t) throw new IllegalStateException(where + " 의 " + s.id() + " 는 stickers.json 에서 " + s.tier() + " 인데 " + t + " 칸에 있어요");
                if (!listed.add(s.id())) throw new IllegalStateException(where + " 에 같은 스티커가 두 번 있어요: " + s.id());
            }
        }
        List<Sticker> pool = all.stream().filter(s -> listed.contains(s.id())).toList();   // 풀은 스티커 표의 순서로
        for (StickerTier t : odds.keySet()) {
            if (pool.stream().noneMatch(s -> s.tier() == t)) throw new IllegalStateException(where + " 에 " + t + " 등급 스티커가 하나도 없어요");
        }
        if (noRepeat && pool.size() < size) throw new IllegalStateException(where + " 의 스티커가 한 봉지(size)보다 적어요");

        Pity pity = null;
        if (n.has("pity") && !n.get("pity").isNull()) {
            JsonNode p = n.get("pity");
            String pw = where + ".pity";
            requireObject(p, pw);
            requireKnownFields(p, Set.of("tier", "after", "slot"), pw);
            StickerTier pt = tierId(text(p, "tier", pw), pw);
            if (!odds.containsKey(pt)) throw new IllegalStateException(pw + " 의 tier 가 봉지에 없는 등급이에요: " + pt);
            int after = positiveInt(p, "after", pw);
            int slot = positiveInt(p, "slot", pw);
            if (slot > size) throw new IllegalStateException(pw + " 의 slot 이 size 보다 커요");
            pity = new Pity(pt, after, slot);
        }
        return new Pack(id, name, emoji, size, noRepeat, Collections.unmodifiableMap(odds), pity, price, inkDailyCap,
                List.copyOf(multi), pool);
    }

    /** {"ink": 150, "redInk": 1, "coupon": 1} → 값을 내는 것마다의 한 봉지 값 (모두 0 보다 큰 정수) */
    private static Map<PackPay, Integer> payInts(JsonNode n, String where) {
        requireObject(n, where);
        Map<PackPay, Integer> out = new EnumMap<>(PackPay.class);
        for (Iterator<String> it = n.fieldNames(); it.hasNext(); ) {
            String k = it.next();
            if (k.startsWith("_")) continue;
            PackPay pay = PRICE_KEYS.get(k);
            if (pay == null) throw new IllegalStateException(where + " 에 모르는 칸이 있어요: " + k + " (ink · redInk · coupon)");
            out.put(pay, positiveInt(n, k, where));
        }
        return Collections.unmodifiableMap(out);
    }

    /** 등급 확률: 0 보다 크고 합이 1 (오차 1e-9) */
    private static Map<StickerTier, BigDecimal> tierOdds(JsonNode n, String where) {
        requireObject(n, where);
        Map<StickerTier, BigDecimal> out = new EnumMap<>(StickerTier.class);
        BigDecimal sum = BigDecimal.ZERO;
        for (Iterator<String> it = n.fieldNames(); it.hasNext(); ) {
            String k = it.next();
            if (k.startsWith("_")) continue;
            StickerTier t = tierId(k, where);
            JsonNode v = n.get(k);
            if (!v.isNumber()) throw new IllegalStateException(where + "." + k + " 는 숫자여야 해요");
            BigDecimal c = v.decimalValue();
            if (c.signum() <= 0 || c.compareTo(BigDecimal.ONE) > 0) throw new IllegalStateException(where + "." + k + " 는 0 보다 크고 1 이하여야 해요");
            out.put(t, c);
            sum = sum.add(c);
        }
        if (out.isEmpty()) throw new IllegalStateException(where + " 가 비었어요");
        if (sum.subtract(BigDecimal.ONE).abs().compareTo(new BigDecimal("1e-9")) > 0) {
            throw new IllegalStateException(where + " 의 합이 1 이 아니에요: " + sum.toPlainString());
        }
        return out;
    }

    private static Starter starter(JsonNode n, String where, Map<String, Sticker> byId, Map<String, Pack> packs) {
        requireObject(n, where);
        requireKnownFields(n, Set.of("stickers", "coupons"), where);
        JsonNode arr = required(n, "stickers", where);
        if (!arr.isArray()) throw new IllegalStateException(where + ".stickers 는 배열이어야 해요");
        List<Sticker> list = new ArrayList<>();
        for (JsonNode e : arr) {
            Sticker s = e.isTextual() ? byId.get(e.asText()) : null;
            if (s == null) throw new IllegalStateException(where + " 에 없는 스티커가 있어요: " + e);
            if (list.contains(s)) throw new IllegalStateException(where + " 에 같은 스티커가 두 번 있어요: " + s.id());
            list.add(s);
        }
        Map<String, Integer> coupons = new LinkedHashMap<>();
        if (n.has("coupons")) {
            JsonNode c = n.get("coupons");
            requireObject(c, where + ".coupons");
            for (Iterator<String> it = c.fieldNames(); it.hasNext(); ) {
                String k = it.next();
                if (k.startsWith("_")) continue;
                if (!packs.containsKey(k)) throw new IllegalStateException(where + ".coupons 에 없는 봉지가 있어요: " + k);
                coupons.put(k, positiveInt(c, k, where + ".coupons"));
            }
        }
        return new Starter(List.copyOf(list), Collections.unmodifiableMap(coupons));
    }

    private static DustRules dust(JsonNode n, String where) {
        requireObject(n, where);
        requireKnownFields(n, Set.of("name", "dupe", "cost"), where);
        String name = n.has("name") ? text(n, "name", where) : "별가루";
        Map<StickerTier, Integer> dupe = tierInts(required(n, "dupe", where), where + ".dupe", false);
        Map<StickerTier, Integer> cost = tierInts(required(n, "cost", where), where + ".cost", true);
        return new DustRules(name, Collections.unmodifiableMap(dupe), Collections.unmodifiableMap(cost));
    }

    /** 등급 넷이 다 있어야 한다 */
    private static Map<StickerTier, Integer> tierInts(JsonNode n, String where, boolean positive) {
        requireObject(n, where);
        requireKnownFields(n, Set.of("BASIC", "STAR", "SHINY", "RAINBOW"), where);
        Map<StickerTier, Integer> out = new EnumMap<>(StickerTier.class);
        for (StickerTier t : StickerTier.values()) {
            out.put(t, positive ? positiveInt(n, t.name(), where) : nonNegativeInt(n, t.name(), where));
        }
        return out;
    }

    private static HuntRules hunt(JsonNode n, String where, Map<String, Pack> packs) {
        requireObject(n, where);
        requireKnownFields(n, Set.of("couponChance", "couponPack", "couponDailyCap", "stickerChance", "stickerFrom", "stickerDailyCap"), where);
        BigDecimal cc = chanceValue(n, "couponChance", where);
        BigDecimal sc = chanceValue(n, "stickerChance", where);
        String couponPack = text(n, "couponPack", where);
        String stickerFrom = text(n, "stickerFrom", where);
        if (!packs.containsKey(couponPack)) throw new IllegalStateException(where + ".couponPack 이 없는 봉지예요: " + couponPack);
        if (!packs.containsKey(stickerFrom)) throw new IllegalStateException(where + ".stickerFrom 이 없는 봉지예요: " + stickerFrom);
        return new HuntRules(cc, couponPack, nonNegativeInt(n, "couponDailyCap", where), sc, stickerFrom, nonNegativeInt(n, "stickerDailyCap", where));
    }

    private static BigDecimal chanceValue(JsonNode n, String field, String where) {
        JsonNode v = required(n, field, where);
        if (!v.isNumber()) throw new IllegalStateException(where + "." + field + " 는 숫자여야 해요");
        BigDecimal c = v.decimalValue();
        if (c.signum() < 0 || c.compareTo(BigDecimal.ONE) > 0) throw new IllegalStateException(where + "." + field + " 는 0 ~ 1 이어야 해요");
        return c;
    }

    // ── 칸 읽기

    private static StickerTier tierId(String raw, String where) {
        try {
            return StickerTier.valueOf(raw);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(where + " 의 등급을 몰라요: " + raw);
        }
    }

    private static void requireObject(JsonNode n, String where) {
        if (n == null || !n.isObject()) throw new IllegalStateException(where + " 는 객체여야 해요");
    }

    /** 모르는 칸이 있으면 거절한다. 밑줄(_)로 시작하는 칸은 설명이라 넘어간다 */
    private static void requireKnownFields(JsonNode n, Set<String> known, String where) {
        for (Iterator<String> it = n.fieldNames(); it.hasNext(); ) {
            String f = it.next();
            if (!f.startsWith("_") && !known.contains(f)) throw new IllegalStateException(where + " 에 모르는 칸이 있어요: " + f);
        }
    }

    private static JsonNode required(JsonNode n, String field, String where) {
        JsonNode v = n.get(field);
        if (v == null || v.isNull()) throw new IllegalStateException(where + " 에 " + field + " 가 없어요");
        return v;
    }

    private static String text(JsonNode n, String field, String where) {
        JsonNode v = required(n, field, where);
        if (!v.isTextual() || v.asText().isBlank()) throw new IllegalStateException(where + " 의 " + field + " 는 비어 있지 않은 글자여야 해요");
        return v.asText();
    }

    private static String optionalText(JsonNode n, String field, String where) {
        JsonNode v = n.get(field);
        if (v == null || v.isNull()) return null;
        return text(n, field, where);
    }

    private static boolean bool(JsonNode n, String field, String where) {
        JsonNode v = required(n, field, where);
        if (!v.isBoolean()) throw new IllegalStateException(where + " 의 " + field + " 는 true/false 여야 해요");
        return v.asBoolean();
    }

    private static int positiveInt(JsonNode n, String field, String where) {
        int v = nonNegativeInt(n, field, where);
        if (v <= 0) throw new IllegalStateException(where + " 의 " + field + " 는 0 보다 커야 해요");
        return v;
    }

    private static int nonNegativeInt(JsonNode n, String field, String where) {
        JsonNode v = required(n, field, where);
        if (!v.isInt() || v.asInt() < 0) throw new IllegalStateException(where + " 의 " + field + " 는 0 이상의 정수여야 해요");
        return v.asInt();
    }
}
